package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.mhp.FunctionNames
import org.jetbrains.kotlin.mhp.analysis.AnalysisState
import org.jetbrains.kotlin.mhp.analysis.InstanceAccess
import org.jetbrains.kotlin.mhp.analysis.foldM
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.mapToSet
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.ArgumentBindings
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallSiteId
import org.jetbrains.kotlin.mhp.models.Resolution
import org.jetbrains.kotlin.mhp.models.ResolutionEnvironment
import org.jetbrains.kotlin.mhp.models.SyntheticValue
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.classSemantics
import org.jetbrains.kotlin.mhp.models.closureOrNull
import org.jetbrains.kotlin.mhp.models.dereference
import org.jetbrains.kotlin.mhp.models.enter
import org.jetbrains.kotlin.mhp.models.resolve
import org.jetbrains.kotlin.mhp.models.toArgumentSymbol
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.services.mhpStateStorage

class AnalysisVisitor(
    private val context: CheckerContext,
    private val accessBuildingVisitor: AccessBuildingVisitor,
) : AccessTree.Visitor<ResolutionEnvironment, AnalysisState>() {
    private val activeCallSites = mutableSetOf<CallSiteId>()

    fun analyze(tree: AccessTree): AnalysisState = visit(tree, ArgumentBindings.empty)

    override fun visitEmpty(data: ResolutionEnvironment): AnalysisState = AnalysisState.empty

    override fun visitAccess(
        access: AccessTree.Access,
        data: ResolutionEnvironment,
    ): AnalysisState = accessValues(access.vars, access.type, data)

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: ResolutionEnvironment,
    ): AnalysisState = branch.children.map { visit(it, data) }.foldM(AnalysisState::branch)

    override fun visitCall(
        call: AccessTree.Call,
        data: ResolutionEnvironment,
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
        data: ResolutionEnvironment,
    ): AnalysisState {
        val arguments = data.resolve(call.arguments).withInheritedCoroutineContext(call)
        val result = if (arguments.hasClosures) {
            visit(callee, arguments.onlyClosures())
        } else {
            context.session.mhpStateStorage
                .getOrCompute(call.symbol) {
                    analyze(callee)
                }
        }

        return result
            .prependCallSite(call.location)
            .withoutRacesOn(call.arguments.symbols, context.session)
            .bindArguments(arguments)
            .instantiateDynamic()
    }

    private fun ArgumentBindings.withInheritedCoroutineContext(call: AccessTree.Call): ArgumentBindings {
        if (
            call.symbol.callableId != FunctionNames.launch &&
            call.symbol.callableId != FunctionNames.async
        ) {
            return this
        }

        val contextParameter = call.symbol.valueParameterSymbols
            .first()
            .toArgumentSymbol()
        return withDefault(
            contextParameter,
            Resolution.Instance(ValueInstance.fromSymbol(SyntheticValue.InheritedCoroutineContext)),
        )
    }

    override fun visitContext(
        context: AccessTree.Context,
        data: ResolutionEnvironment,
    ): AnalysisState {
        val resolved = data.resolve(context.context)
        return visit(context.child, data).contexted(resolved)
    }

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: ResolutionEnvironment,
    ): AnalysisState {
        val closure = data.closureOrNull(invoke.symbol)
            ?: return when (val target = data.dereference(invoke.symbol)) {
                is Resolution.Instance ->
                    accessValues(listOf(ArgumentValue.Value(target.symbol)) + invoke.args, data)

                is Resolution.Opaque -> accessValues(invoke.args, data)
            }

        val arguments = data.resolve(closure.bind(invoke.args, invoke.argumentSources))
        val invokeScope = closure.definitionEnvironment.enter(arguments)
        val result = if (invokeScope.hasClosures) {
            visit(closure.tree, invokeScope)
        } else {
            visit(closure.tree, closure.definitionEnvironment)
        }

        return result
            .prependCallSite(invoke.location)
            .bindArguments(arguments)
            .instantiateDynamic()
    }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: ResolutionEnvironment,
    ): AnalysisState {
        val context = data.resolve(launch.context)
        val scope = data.resolve(launch.scope)
        return visit(launch.child, data)
            .contexted(context)
            .launch(scope)
    }

    override fun visitLocals(
        locals: AccessTree.Meta.Locals,
        data: ResolutionEnvironment,
    ): AnalysisState {
        val child = visit(locals.child, data)
        val resolvedLocals = locals.locals.mapToSet {
            (data.referenceOrNull(it) as? Resolution.Instance)?.symbol ?: it
        }
        return child.instantiateLocals(resolvedLocals)
    }

    override fun visitSources(
        sources: AccessTree.Meta.Sources,
        data: ResolutionEnvironment,
    ): AnalysisState {
        val resolvedSources = buildMap {
            sources.sources.forEach { (symbol, source) ->
                put(symbol, source)
                (data.referenceOrNull(symbol) as? Resolution.Instance)?.let { put(it.symbol, source) }
            }
        }
        return visit(sources.child, data)
            .withInliningSources(resolvedSources, sources.defaultSource)
    }

    override fun visitRepeat(
        repeat: AccessTree.Repeat,
        data: ResolutionEnvironment,
    ): AnalysisState = visit(repeat.child, data).repeat(repeat.location)

    override fun visitScope(
        scope: AccessTree.Scope,
        data: ResolutionEnvironment,
    ): AnalysisState = visit(scope.child, data).scoped()

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: ResolutionEnvironment,
    ): AnalysisState = seq.children.map { visit(it, data) }.foldM(AnalysisState::seq)

    private fun accessValues(
        values: List<ArgumentValue>,
        type: AccessType,
        scope: ResolutionEnvironment,
    ): AnalysisState = AnalysisState.acs(resolveAccesses(values, scope) { type })

    private fun accessValues(
        values: List<ArgumentValue>,
        scope: ResolutionEnvironment,
    ): AnalysisState {
        val accesses = resolveAccesses(values, scope) {
            if (it.symbol.classSemantics(context.session) != null) {
                AccessType.THREAD_SAFE
            } else {
                AccessType.UNKNOWN
            }
        }
        return AnalysisState.acs(accesses).seq(accessClosures(values, scope))
    }

    private fun resolveAccesses(
        values: List<ArgumentValue>,
        scope: ResolutionEnvironment,
        accessType: (Resolution.Instance) -> AccessType,
    ): Set<InstanceAccess> =
        values.mapNotNullToSet { value ->
            val symbol = (value as? ArgumentValue.Value)?.symbol ?: return@mapNotNullToSet null
            val resolved = scope.dereference(value) as? Resolution.Instance ?: return@mapNotNullToSet null
            InstanceAccess(ValueInstance.fromSymbol(symbol), accessType(resolved))
        }

    private fun accessClosures(
        values: List<ArgumentValue>,
        scope: ResolutionEnvironment,
    ): AnalysisState {
        // TODO: unlike visitCall/visitInvoke, an escaping closure is visited without
        //  prependCallSite/bindArguments/instantiateDynamic. Decide whether that is intended.
        val trees = values
            .mapNotNull { scope.closureOrNull(it) }
            .map { closure ->
                val arguments = scope.resolve(closure.bind(emptyList()))
                visit(closure.tree, closure.definitionEnvironment.enter(arguments))
            }

        return trees.foldM(AnalysisState::seq)
    }

    private fun approximateRecursiveCall(siteId: CallSiteId): AnalysisState {
        context.session.mhpFindingsCollector.addWarning(
            key = "RECURSIVE_CALL_APPROXIMATED",
            detail = "${siteId.callee.callableId} at ${siteId.location}",
        )

        return AnalysisState.empty
    }
}
