package org.jetbrains.kotlin.mhp.models

internal object LocalPruningVisitor : AccessTree.Visitor<Set<ValueSymbol>, AccessTree>() {
    override fun visitEmpty(data: Set<ValueSymbol>): AccessTree = AccessTree.Empty

    override fun visitAccess(
        access: AccessTree.Access,
        data: Set<ValueSymbol>,
    ): AccessTree = access.mapVars { it.pruneLocals(data) }

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: Set<ValueSymbol>,
    ): AccessTree = visitChildren(branch, data)

    override fun visitCall(
        call: AccessTree.Call,
        data: Set<ValueSymbol>,
    ): AccessTree = call.mapArguments { it.pruneLocals(data) }

    override fun visitContext(
        context: AccessTree.Context,
        data: Set<ValueSymbol>,
    ): AccessTree = visitChildren(context, data)

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: Set<ValueSymbol>,
    ): AccessTree = invoke.mapArgs { it.pruneLocals(data) }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: Set<ValueSymbol>,
    ): AccessTree = visitChildren(launch, data)

    override fun visitLocals(
        locals: AccessTree.Meta.Locals,
        data: Set<ValueSymbol>,
    ): AccessTree = visit(locals.child, data + locals.locals)

    override fun visitSources(
        sources: AccessTree.Meta.Sources,
        data: Set<ValueSymbol>,
    ): AccessTree =
        sources.mapContent(
            transformChild = { visit(it, data) },
            transformSources = { it.filterKeys { symbol -> symbol !in data } },
        )

    override fun visitRepeat(
        repeat: AccessTree.Repeat,
        data: Set<ValueSymbol>,
    ): AccessTree = visitChildren(repeat, data)

    override fun visitScope(
        scope: AccessTree.Scope,
        data: Set<ValueSymbol>,
    ): AccessTree = visitChildren(scope, data)

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: Set<ValueSymbol>,
    ): AccessTree = visitChildren(seq, data)

    private fun visitChildren(
        tree: AccessTree,
        data: Set<ValueSymbol>,
    ): AccessTree = tree.mapChildren { visit(it, data) }
}
