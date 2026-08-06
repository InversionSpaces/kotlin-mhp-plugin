package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.mhp.FunctionNames
import org.jetbrains.kotlin.mhp.analysis.MHPAccess
import org.jetbrains.kotlin.mhp.analysis.MHPContext
import org.jetbrains.kotlin.mhp.analysis.MHPState
import org.jetbrains.kotlin.mhp.analysis.contextIdentity
import org.jetbrains.kotlin.mhp.analysis.foldM
import org.jetbrains.kotlin.mhp.analysis.isRace
import org.jetbrains.kotlin.mhp.analysis.toMHPAccess
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.AnalysisScope
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallSiteId
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.classSemantics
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
    ): MHPState = accessValues(access.vars, access.type, data)

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: AnalysisScope,
    ): MHPState = branch.children.map { visit(it, data) }.foldM(MHPState::branch)

    override fun visitCall(
        call: AccessTree.Call,
        data: AnalysisScope,
    ): MHPState {
        val callee = accessBuildingVisitor.getAccessTree(call.symbol)
            ?: return accessValues(call.arguments.values(), data)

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
        val resolvedArguments = buildMap {
            putAll(data.resolve(call.arguments))
            addSpecialArguments(call)
        }
        val callScope = data.enterCall(
            arguments = resolvedArguments,
            location = call.location,
        )

        if (resolvedArguments.values.any { it.isTree }) {
            return visit(callee, callScope)
        }

        return context.session.mhpStateStorage
            .getOrCompute(call.symbol) {
                analyze(callee)
            }
            // Optimization, reporting correction:
            // if pair is a race inside the callee already,
            // do not report it up the stack.
            .withoutRaces()
            .substitute(callScope)
    }

    private fun MutableMap<ValueSymbol, AnalysisScope.ResolvedValue>.addSpecialArguments(
        call: AccessTree.Call,
    ) {
        if (
            call.symbol.callableId != FunctionNames.launch &&
            call.symbol.callableId != FunctionNames.async
        ) return

        val contextParameter = ValueSymbol.Value(call.symbol.valueParameterSymbols.first())
        putIfAbsent(
            contextParameter,
            AnalysisScope.ResolvedValue.Value(ArgumentValue.Context(CoroutineContext.Current)),
        )
    }

    override fun visitContext(
        context: AccessTree.Context,
        data: AnalysisScope,
    ): MHPState =
        visit(context.child, data)
            .contexted(MHPContext.stableOrUnknown(data.resolve(context.context)))

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: AnalysisScope,
    ): MHPState =
        when (val resolved = data.resolve(invoke.symbol)) {
            is AnalysisScope.ResolvedValue.Tree -> {
                val value = resolved.value
                val arguments = value.bind(invoke.args)
                val invokeScope = data.enterInvoke(resolved.definitionScope, arguments)
                visit(value.tree, resolved.definitionScope)
                    // Optimization, reporting correction:
                    // if pair is a race inside the callee already,
                    // do not report it up the stack.
                    .withoutRaces()
                    .substitute(invokeScope)
            }

            is AnalysisScope.ResolvedValue.Value ->
                when (val value = resolved.value) {
                    is ArgumentValue.Reference ->
                        accessValues(listOf(value) + invoke.args, data)

                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                    -> accessValues(invoke.args, data)

                    is ArgumentValue.Context -> error("Can't invoke coroutine context")
                    is ArgumentValue.Scope -> error("Can't invoke coroutine scope")
                    is ArgumentValue.Tree -> error("Resolved tree has no definition scope")
                }
        }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: AnalysisScope,
    ): MHPState =
        visit(launch.child, data)
            .contexted(MHPContext.stableOrUnknown(data.resolve(launch.context)))
            .launch(data.resolve(launch.scope))

    override fun visitLocals(
        locals: AccessTree.Meta.Locals,
        data: AnalysisScope,
    ): MHPState {
        val child = visit(locals.child, data)
        val resolvedLocals = locals.locals.mapNotNullTo(mutableSetOf()) {
            (data.resolve(it).value as? ArgumentValue.Reference)?.symbol
        }
        val escaped = child.freshenContexts { confined ->
            confined is CoroutineContext.Reference && confined.symbol.rootSymbol in resolvedLocals
        }
        val newAcs = escaped.acs.filterNotTo(mutableSetOf()) { it.symbol.rootSymbol in resolvedLocals }
        val newPar = escaped.par.filterNotTo(mutableSetOf()) { it.symbol.rootSymbol in resolvedLocals }
        return MHPState(newAcs, newPar, escaped.mhp)
    }

    override fun visitSources(
        sources: AccessTree.Meta.Sources,
        data: AnalysisScope,
    ): MHPState {
        val resolvedSources = buildMap {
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
    ): MHPState =
        visit(repeat.child, data)
            .freshenContexts { it is CoroutineContext.Dynamic }
            .repeat()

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

    private fun accessValues(
        values: List<ArgumentValue>,
        type: AccessType,
        scope: AnalysisScope,
    ): MHPState = accessValues(values, scope) { type }

    private fun accessValues(
        values: List<ArgumentValue>,
        scope: AnalysisScope,
    ): MHPState =
        accessValues(values, scope) {
            if (it.symbol.classSemantics(context.session) != null) {
                AccessType.THREAD_SAFE
            } else {
                AccessType.UNKNOWN
            }
        }

    private fun accessValues(
        values: List<ArgumentValue>,
        scope: AnalysisScope,
        accessType: (ArgumentValue.Reference) -> AccessType,
    ): MHPState {
        val resolved = values.map { scope.resolve(it) }
        // Do not report a race if a reference is passed in multiple function arguments
        val accesses = resolved
            .mapNotNullToSet { it.reference }
            .mapNotNullToSet { it.toMHPAccess(accessType(it)) }
            .let { MHPState.acs(it) }
        val trees = resolved
            .filterIsInstance<AnalysisScope.ResolvedValue.Tree>()
            .map { tree ->
                val treeArguments = tree.value.bind(emptyList())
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

    private fun MHPState.freshenContexts(shouldFreshen: (CoroutineContext) -> Boolean): MHPState {
        fun freshen(access: MHPAccess): MHPAccess {
            if (access.context is MHPContext.Fresh) return access
            val identity = access.context.contextIdentity(context.session) ?: return access
            val origin = identity.origin ?: return access
            return if (shouldFreshen(origin)) {
                access.replaceContext(MHPContext.fresh(origin))
            } else {
                access
            }
        }

        return MHPState(
            acs = acs.mapTo(mutableSetOf()) { freshen(it) },
            par = par.mapTo(mutableSetOf()) { freshen(it) },
            mhp = mhp,
        )
    }

    private fun MHPState.withoutRaces(): MHPState =
        MHPState(
            acs = acs,
            par = par,
            mhp = mhp.filterNotTo(mutableSetOf()) { it.isRace(context.session) },
        )
}
