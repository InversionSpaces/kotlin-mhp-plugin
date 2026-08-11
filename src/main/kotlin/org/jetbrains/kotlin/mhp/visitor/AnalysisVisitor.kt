package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.mhp.FunctionNames
import org.jetbrains.kotlin.mhp.analysis.MHPAccess
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.models.*
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.services.mhpStateStorage
import org.jetbrains.kotlin.mhp.visitor.AnalysisState.Companion.foldM

class AnalysisVisitor(
    private val context: CheckerContext,
    private val accessBuildingVisitor: AccessBuildingVisitor,
) : AccessTree.Visitor<AnalysisScope, AnalysisState>() {
    private val activeCallSites = mutableSetOf<CallSiteId>()

    fun analyze(tree: AccessTree): AnalysisState = visit(tree, AnalysisScope.root())

    override fun visitEmpty(data: AnalysisScope): AnalysisState = AnalysisState.empty

    override fun visitAccess(
        access: AccessTree.Access,
        data: AnalysisScope,
    ): AnalysisState = accessValues(access.vars, access.type, data)

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: AnalysisScope,
    ): AnalysisState = branch.children.map { visit(it, data) }.foldM(AnalysisState::branch)

    override fun visitCall(
        call: AccessTree.Call,
        data: AnalysisScope,
    ): AnalysisState {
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
    ): AnalysisState {
        val resolvedArguments = buildMap {
            putAll(data.resolve(call.arguments))
            addSpecialArguments(call)
        }
        val hasTreeArguments = resolvedArguments.values.any { it.isTree }
        val result = if (hasTreeArguments) {
            val callScope = data.enterCall(arguments = resolvedArguments.filterValues { it.isTree })
            visit(callee, callScope)
        } else {
            context.session.mhpStateStorage
                .getOrCompute(call.symbol) {
                    analyze(callee)
                }
        }

        val substitutionScope = AnalysisScope.resolved(
            arguments = oneLevelArguments(call.arguments, resolvedArguments),
        )
        val parameters = call.arguments.symbols

        return result
            .prependCallSite(call.location)
            .mapState { withoutRacesOn(parameters, context.session) }
            .mapState { bindArguments(substitutionScope, call.arguments) }
            .withLocals(resolvedArguments.values.localsFromDynamic())
    }

    private fun MutableMap<ArgumentSymbol, AnalysisScope.ResolvedValue>.addSpecialArguments(
        call: AccessTree.Call,
    ) {
        if (
            call.symbol.callableId != FunctionNames.launch &&
            call.symbol.callableId != FunctionNames.async
        ) return

        val contextParameter = call.symbol.valueParameterSymbols.first().toArgumentSymbol()
        putIfAbsent(
            contextParameter,
            AnalysisScope.ResolvedValue.Value(
                ArgumentValue.Reference(SyntheticValue.InheritedCoroutineContext),
            ),
        )
    }

    override fun visitContext(
        context: AccessTree.Context,
        data: AnalysisScope,
    ): AnalysisState {
        val resolved = data.resolve(context.context)
        return visit(context.child, data)
            .mapState { contexted(resolved) }
    }

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: AnalysisScope,
    ): AnalysisState =
        when (val resolved = data.resolve(invoke.symbol)) {
            is AnalysisScope.ResolvedValue.Tree -> {
                val value = resolved.value
                val arguments = invoke.bind(value)
                val resolvedInvokeArguments = data.resolve(arguments)
                val invokeScope = data.enterInvoke(resolved.definitionScope, arguments)
                val result = if (invokeScope.hasTreeBinding) {
                    visit(value.tree, invokeScope)
                } else {
                    visit(value.tree, resolved.definitionScope)
                }
                result.prependCallSite(invoke.location)
                    .mapState {
                        bindArguments(
                            scope = AnalysisScope.resolved(oneLevelArguments(arguments, resolvedInvokeArguments)),
                            arguments = arguments,
                        )
                    }
                    .withLocals(resolvedInvokeArguments.values.localsFromDynamic())
            }

            is AnalysisScope.ResolvedValue.Value ->
                when (val value = resolved.value) {
                    is ArgumentValue.Reference ->
                        accessValues(listOf(value) + invoke.args, data)

                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                        -> accessValues(invoke.args, data)

                    is ArgumentValue.Tree -> error("Resolved tree has no definition scope")
                }
        }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: AnalysisScope,
    ): AnalysisState {
        val resolvedContext = data.resolve(launch.context)
        val resolvedScope = data.resolve(launch.scope)
        return visit(launch.child, data)
            .mapState { contexted(resolvedContext) }
            .launch(resolvedScope)
    }

    override fun visitLocals(
        locals: AccessTree.Meta.Locals,
        data: AnalysisScope,
    ): AnalysisState {
        val child = visit(locals.child, data)
        val resolvedLocals = locals.locals.mapNotNullToSet {
            data.resolve(it).reference?.symbol
        }
        return child.withLocals(resolvedLocals)
    }

    override fun visitSources(
        sources: AccessTree.Meta.Sources,
        data: AnalysisScope,
    ): AnalysisState {
        val resolvedSources = buildMap {
            sources.sources.forEach { (symbol, source) ->
                put(symbol, source)
                data.resolve(symbol).reference?.let { put(it.symbol, source) }
            }
        }
        return visit(sources.child, data)
            .mapState { withInliningSources(resolvedSources, sources.defaultSource) }
    }

    override fun visitRepeat(
        repeat: AccessTree.Repeat,
        data: AnalysisScope,
    ): AnalysisState = visit(repeat.child, data).repeat(repeat.location)

    override fun visitScope(
        scope: AccessTree.Scope,
        data: AnalysisScope,
    ): AnalysisState = visit(scope.child, data)
        .scoped(data.resolve(scope.scope))

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: AnalysisScope,
    ): AnalysisState = seq.children.map { visit(it, data) }.foldM(AnalysisState::seq)

    private fun accessValues(
        values: List<ArgumentValue>,
        type: AccessType,
        scope: AnalysisScope,
    ): AnalysisState = accessValues(values, scope) { type }

    private fun accessValues(
        values: List<ArgumentValue>,
        scope: AnalysisScope,
    ): AnalysisState =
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
    ): AnalysisState {
        val resolved = values.map { it to scope.resolve(it) }
        val accesses = resolved
            .mapNotNullToSet { (argument, value) ->
                val reference = value.reference ?: return@mapNotNullToSet null
                val symbol = (argument as? ArgumentValue.Reference)
                    ?.symbol
                    ?: return@mapNotNullToSet null
                MHPAccess.current(symbol, accessType(reference))
            }
            .let { AnalysisState.acs(it) }
        val trees = resolved
            .map { (_, value) -> value }
            .filterIsInstance<AnalysisScope.ResolvedValue.Tree>()
            .map { tree ->
                val treeArguments = tree.value.bind(emptyList())
                visit(tree.value.tree, scope.enterInvoke(tree.definitionScope, treeArguments))
            }

        return (listOf(accesses) + trees).foldM(AnalysisState::seq)
    }

    private fun approximateRecursiveCall(siteId: CallSiteId): AnalysisState {
        context.session.mhpFindingsCollector.addWarning(
            key = "RECURSIVE_CALL_APPROXIMATED",
            detail = "${siteId.callee.callableId} at ${siteId.location}",
        )

        return AnalysisState.empty
    }

    private fun Collection<AnalysisScope.ResolvedValue>.localsFromDynamic(): Set<ValueSymbol> =
        mapNotNullToSet { it.reference?.symbol?.dynamic() }

    private fun oneLevelArguments(
        arguments: CallArgumentMapping,
        resolved: Map<ArgumentSymbol, AnalysisScope.ResolvedValue>,
    ): Map<ArgumentSymbol, AnalysisScope.ResolvedValue> =
        resolved.mapValues { (parameter, resolvedValue) ->
            val value = arguments[parameter] ?: return@mapValues resolvedValue
            if (value is ArgumentValue.Tree) resolvedValue else AnalysisScope.ResolvedValue.Value(value)
        }

}
