package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.ValueSymbol

class MHPState(
    val acs: List<MHPAccess> = listOf(),
    val par: List<MHPAccess> = listOf(),
    val mhp: List<Pair<MHPAccess, MHPAccess>> = listOf(),
) {
    fun render(): String = """
        acs: [
        ${acs.joinToString("\n") { it.render() }}
        ]
        par: [
        ${par.joinToString("\n") { it.render() }}
        ]
        mhp: [
        ${mhp.joinToString("\n") { "${it.first.render()} | ${it.second.render()}" }}
        ]
    """.trimIndent()

    fun seq(next: MHPState): MHPState {
        val newAcs = acs + next.acs
        val newPar = par + next.par
        val newMhp = mhp + next.mhp + next.acs.crossProduct(par)

        return MHPState(newAcs, newPar, newMhp)
    }

    fun branch(other: MHPState): MHPState {
        val newAcs = acs + other.acs
        val newPar = par + other.par
        val newMhp = mhp + other.mhp

        return MHPState(newAcs, newPar, newMhp)
    }

    fun repeat(): MHPState {
        val newMhp = mhp + acs.crossProduct(par)

        return MHPState(acs, par, newMhp)
    }

    fun launch(scope: CoroutineScope): MHPState {
        val newAcs = acs.map { it.replaceCurrentScope(scope) }
        val newMhp = mhp.map { it.replaceCurrentScope(scope) }

        return MHPState(newAcs, newAcs, newMhp)
    }

    fun scoped(scope: ScopeId): MHPState {
        val newPar = par.filterNot { it.isInScope(scope) }

        return MHPState(acs, newPar, mhp)
    }

    fun contexted(context: CoroutineContext): MHPState {
        val newAcs = acs.map { it.replaceCurrentContext(context) }
        val newPar = par.map { it.replaceCurrentContext(context) }
        val newMhp = mhp.map { it.replaceCurrentContext(context) }

        return MHPState(newAcs, newPar, newMhp)
    }

    fun withInliningSources(sources: Map<ValueSymbol, ResolvedSource>, defaultSource: ResolvedSource): MHPState {
        val newAcs = acs.map { it.withInliningSources(sources, defaultSource) }
        val newPar = par.map { it.withInliningSources(sources, defaultSource) }
        val newMhp = mhp.map { it.withInliningSources(sources, defaultSource) }

        return MHPState(newAcs, newPar, newMhp)
    }

    companion object {
        val empty: MHPState = MHPState()

        fun acs(acs: List<MHPAccess>): MHPState = MHPState(acs = acs)
    }
}

fun AccessTree.mhpAnalyze(): MHPState = fold { node, foldedChildren ->
    when (node) {
        is AccessTree.Empty -> MHPState.empty

        is AccessTree.Access -> node.vars.mapNotNull {
            it.toMHPAccess()
        }.let { MHPState(acs = it) }

        is AccessTree.Invoke -> {
            val symbolAccess = listOfNotNull(node.symbol.toMHPAccess())
            val argAccesses = node.args.mapNotNull { it.toMHPAccess() }
            MHPState(acs = symbolAccess + argAccesses)
        }

        is AccessTree.Seq ->
            foldedChildren.foldM(MHPState::seq)

        is AccessTree.Repeat ->
            foldedChildren.single().repeat()

        is AccessTree.Branch ->
            foldedChildren.foldM(MHPState::branch)

        is AccessTree.Launch ->
            foldedChildren.single().launch(node.scope)

        is AccessTree.Scope ->
            foldedChildren.single().scoped(node.scope)

        is AccessTree.Context ->
            foldedChildren.single().contexted(node.context)

        is AccessTree.Meta.Sources ->
            foldedChildren.single().withInliningSources(node.sources, node.defaultSource)

        is AccessTree.Meta.Locals -> {
            val child = foldedChildren.single()
            val newAcs = child.acs.filterNot { it.symbol.rootSymbol in node.locals }
            val newPar = child.par.filterNot { it.symbol.rootSymbol in node.locals }
            MHPState(newAcs, newPar, child.mhp)
        }

        is AccessTree.Meta.Inlined -> {
            val child = foldedChildren.single()
            MHPState(child.acs, child.par, emptyList())
        }
    }
}