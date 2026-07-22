package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.AccessTree

fun AccessTree.mhpAnalyze(): MHPState =
    fold { node, foldedChildren ->
        when (node) {
            is AccessTree.Empty -> MHPState.empty

            is AccessTree.Access ->
                node.vars
                    .mapNotNullTo(mutableSetOf()) {
                        it.toMHPAccess()
                    }.let { MHPState(acs = it) }

            is AccessTree.Invoke -> {
                val symbolAccess = setOfNotNull(node.symbol.toMHPAccess())
                val argAccesses = node.args.mapNotNullTo(mutableSetOf()) { it.toMHPAccess() }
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
                val newAcs = child.acs.filterNotTo(mutableSetOf()) { it.symbol.rootSymbol in node.locals }
                val newPar = child.par.filterNotTo(mutableSetOf()) { it.symbol.rootSymbol in node.locals }
                MHPState(newAcs, newPar, child.mhp)
            }

            is AccessTree.Meta.Inlined -> {
                val child = foldedChildren.single()
                MHPState(child.acs, child.par, emptySet())
            }
        }
    }
