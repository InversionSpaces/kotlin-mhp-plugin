package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.mhp.analysis.MHPState
import org.jetbrains.kotlin.mhp.analysis.foldM
import org.jetbrains.kotlin.mhp.analysis.toMHPAccess
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AnalysisScope
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallSiteId
import org.jetbrains.kotlin.mhp.models.buildArgumentMapping
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.services.mhpStateStorage

class MhpAnalysisVisitor(
    private val context: CheckerContext,
    private val accessBuildingVisitor: AccessBuildingVisitor,
) : AccessTree.Visitor<AnalysisScope, MHPState>() {
    private val activeCallSites = mutableSetOf<CallSiteId>()

    fun analyze(tree: AccessTree): MHPState = visit(tree, AnalysisScope.root())

    override fun visitEmpty(data: AnalysisScope): MHPState = MHPState.empty

    override fun visitAccess(
        access: AccessTree.Access,
        data: AnalysisScope,
    ): MHPState = analyzeValues(access.vars, data)

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: AnalysisScope,
    ): MHPState = branch.children.map { visit(it, data) }.foldM(MHPState::branch)

    override fun visitCall(
        call: AccessTree.Call,
        data: AnalysisScope,
    ): MHPState {
        val callee =
            accessBuildingVisitor.getAccessTree(call.symbol)
                ?: return analyzeValues(call.arguments.values(), data)

        if (!activeCallSites.add(call.siteId)) {
            return approximateRecursiveCall(call.siteId)
        }

        return try {
            visitCallImpl(call, callee, data)
        } finally {
            activeCallSites.remove(call.siteId)
        }
    }

    private fun visitCallImpl(
        call: AccessTree.Call,
        callee: AccessTree,
        data: AnalysisScope,
    ): MHPState {
        val resolvedArguments = data.resolve(call.arguments)
        val callScope =
            data.enterCall(
                arguments = resolvedArguments,
                location = call.location,
            )

        if (resolvedArguments.values.any { it.isTree }) {
            return visit(callee, callScope)
        }

        return context.session.mhpStateStorage
            .getOrCompute(call.symbol) {
                analyze(callee)
            }.substitute(callScope)
    }

    override fun visitContext(
        context: AccessTree.Context,
        data: AnalysisScope,
    ): MHPState =
        visit(context.child, data)
            .contexted(data.resolve(context.context))

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: AnalysisScope,
    ): MHPState =
        when (val resolved = data.resolve(invoke.symbol)) {
            is AnalysisScope.ResolvedValue.Tree -> {
                val value = resolved.value
                val arguments =
                    buildArgumentMapping {
                        value.args.zip(invoke.args).forEach { (parameter, argument) ->
                            put(parameter, argument)
                        }
                        value.args.drop(invoke.args.size).forEach {
                            put(it, ArgumentValue.Unhandled)
                        }
                    }
                val invokeScope = data.enterInvoke(resolved.definitionScope, arguments)
                visit(value.tree, invokeScope)
            }

            is AnalysisScope.ResolvedValue.Value ->
                when (val value = resolved.value) {
                    is ArgumentValue.Reference ->
                        analyzeValues(
                            listOf(value) + invoke.args,
                            data,
                        )

                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                    -> analyzeValues(invoke.args, data)

                    is ArgumentValue.Scope -> error("Can't invoke coroutine scope")
                    is ArgumentValue.Tree -> error("Resolved tree has no definition scope")
                }
        }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: AnalysisScope,
    ): MHPState =
        visit(launch.child, data)
            .launch(data.resolve(launch.scope))

    override fun visitInlined(
        inlined: AccessTree.Meta.Inlined,
        data: AnalysisScope,
    ): MHPState {
        val child = visit(inlined.child, data)
        return MHPState(child.acs, child.par, emptySet())
    }

    override fun visitLocals(
        locals: AccessTree.Meta.Locals,
        data: AnalysisScope,
    ): MHPState {
        val child = visit(locals.child, data)
        val resolvedLocals =
            locals.locals.mapNotNullTo(mutableSetOf()) {
                (data.resolve(it).value as? ArgumentValue.Reference)?.symbol
            }
        val newAcs = child.acs.filterNotTo(mutableSetOf()) { it.symbol.rootSymbol in resolvedLocals }
        val newPar = child.par.filterNotTo(mutableSetOf()) { it.symbol.rootSymbol in resolvedLocals }
        return MHPState(newAcs, newPar, child.mhp)
    }

    override fun visitSources(
        sources: AccessTree.Meta.Sources,
        data: AnalysisScope,
    ): MHPState {
        val resolvedSources =
            buildMap {
                sources.sources.forEach { (symbol, source) ->
                    val value = data.resolve(symbol).value
                    if (value is ArgumentValue.Reference) {
                        put(value.symbol, source)
                    }
                }
            }
        return visit(sources.child, data)
            .withInliningSources(resolvedSources, sources.defaultSource)
    }

    override fun visitRepeat(
        repeat: AccessTree.Repeat,
        data: AnalysisScope,
    ): MHPState = visit(repeat.child, data).repeat()

    override fun visitScope(
        scope: AccessTree.Scope,
        data: AnalysisScope,
    ): MHPState =
        visit(scope.child, data)
            .scoped(data.resolve(scope.scope))

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: AnalysisScope,
    ): MHPState = seq.children.map { visit(it, data) }.foldM(MHPState::seq)

    private fun analyzeValues(
        values: List<ArgumentValue>,
        scope: AnalysisScope,
    ): MHPState {
        val resolved = values.map { scope.resolve(it) }
        val accesses =
            resolved
                .mapNotNullTo(mutableSetOf()) {
                    (it.value as? ArgumentValue.Reference)?.toMHPAccess()
                }.let { MHPState.acs(it) }
        val trees =
            resolved
                .filterIsInstance<AnalysisScope.ResolvedValue.Tree>()
                .map { tree ->
                    val treeArguments =
                        buildArgumentMapping {
                            tree.value.args.forEach {
                                put(it, ArgumentValue.Unhandled)
                            }
                        }
                    visit(tree.value.tree, scope.enterInvoke(tree.definitionScope, treeArguments))
                }

        return (listOf(accesses) + trees).foldM(MHPState::seq)
    }

    private fun approximateRecursiveCall(siteId: CallSiteId): MHPState {
        context.session.mhpFindingsCollector.addWarning(
            key = "RECURSIVE_CALL_APPROXIMATED",
            detail = "${siteId.callee.callableId} at ${siteId.location}",
        )
        return MHPState.empty
    }
}
