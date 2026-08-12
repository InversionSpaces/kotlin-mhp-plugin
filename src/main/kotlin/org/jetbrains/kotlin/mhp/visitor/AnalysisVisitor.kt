package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.mhp.FunctionNames
import org.jetbrains.kotlin.mhp.analysis.AccessTrace
import org.jetbrains.kotlin.mhp.analysis.AnalysisState
import org.jetbrains.kotlin.mhp.analysis.ExecutionStep
import org.jetbrains.kotlin.mhp.analysis.InstanceAccess
import org.jetbrains.kotlin.mhp.analysis.TrackedAccess
import org.jetbrains.kotlin.mhp.analysis.foldM
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.mapToSet
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.ArgumentBindings
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.BoundResolution
import org.jetbrains.kotlin.mhp.models.CallSiteId
import org.jetbrains.kotlin.mhp.models.LocatedValue
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.Resolution
import org.jetbrains.kotlin.mhp.models.ResolutionEnvironment
import org.jetbrains.kotlin.mhp.models.SyntheticValue
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.classSemantics
import org.jetbrains.kotlin.mhp.models.closureOrNull
import org.jetbrains.kotlin.mhp.models.dereference
import org.jetbrains.kotlin.mhp.models.enter
import org.jetbrains.kotlin.mhp.models.nonSynthetic
import org.jetbrains.kotlin.mhp.models.referenceOrNull
import org.jetbrains.kotlin.mhp.models.resolve
import org.jetbrains.kotlin.mhp.models.resolveFunctionArguments
import org.jetbrains.kotlin.mhp.models.resolveLambdaArguments
import org.jetbrains.kotlin.mhp.models.toArgumentSymbol
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector

class AnalysisVisitor(
    private val context: CheckerContext,
    private val accessBuildingVisitor: AccessBuildingVisitor,
) : AccessTree.Visitor<AnalysisVisitor.AnalysisContext, AnalysisState>() {
    private val activeCallSites = mutableSetOf<CallSiteId>()

    fun analyze(tree: AccessTree): AnalysisState = visit(tree, AnalysisContext(ArgumentBindings.empty))

    override fun visitEmpty(data: AnalysisContext): AnalysisState = AnalysisState.empty

    override fun visitAccess(
        access: AccessTree.Access,
        data: AnalysisContext,
    ): AnalysisState = accessValues(access.values, access.type, data)

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: AnalysisContext,
    ): AnalysisState = branch.children.map { visit(it, data) }.foldM(AnalysisState::branch)

    override fun visitCall(
        call: AccessTree.Call,
        data: AnalysisContext,
    ): AnalysisState {
        val execution = ExecutionStep.FunctionCall(
            callee = call.symbol,
            location = call.location,
        )
        val callee = accessBuildingVisitor.getAccessTree(call.symbol)
            ?: return accessValues(call.arguments.values(), data.enter(execution))

        if (!activeCallSites.add(call.siteId)) {
            return approximateRecursiveCall(call.siteId)
        }

        return try {
            val environment = data.environment
                .resolveFunctionArguments(call.arguments)
                .withInheritedCoroutineContext(call)
            analyzeInvocation(
                body = callee,
                environment = environment,
                location = call.location,
                execution = execution,
                data = data,
            )
        } finally {
            activeCallSites.remove(call.siteId)
        }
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
            BoundResolution(
                Resolution.Instance(ValueInstance.fromSymbol(SyntheticValue.InheritedCoroutineContext)),
            ),
        )
    }

    override fun visitContext(
        context: AccessTree.Context,
        data: AnalysisContext,
    ): AnalysisState {
        val resolved = data.environment.resolve(context.context)
        return visit(context.child, data).contexted(resolved)
    }

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: AnalysisContext,
    ): AnalysisState {
        val invokeLocation = invoke.location as? Location.Source
        val closureBinding = data.environment.closureOrNull(invoke.symbol)
            ?: return when (data.environment.dereference(invoke.symbol).resolution) {
                is Resolution.Instance ->
                    accessValues(
                        listOf(LocatedValue(ArgumentValue.Value(invoke.symbol), invokeLocation)) + invoke.arguments,
                        data,
                    )

                is Resolution.Opaque -> accessValues(invoke.arguments, data)

                is Resolution.Closure -> error("Closure resolution was not returned by closureOrNull")
            }
        val closure = closureBinding.resolution as Resolution.Closure
        val arguments = data.environment.resolveLambdaArguments(closure.bind(invoke.arguments))
        val environment = closure.definitionEnvironment.enter(arguments)
        return analyzeInvocation(
            body = closure.tree,
            environment = environment,
            location = invoke.location,
            execution =
                ExecutionStep.LambdaExpansion(
                    closureBindings = closureBinding.bindings,
                    location = invokeLocation,
                ),
            data = data,
        )
    }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: AnalysisContext,
    ): AnalysisState {
        val context = data.environment.resolve(launch.context)
        val scope = data.environment.resolve(launch.scope)
        return visit(launch.child, data)
            .contexted(context)
            .launch(scope)
    }

    override fun visitLocals(
        locals: AccessTree.Locals,
        data: AnalysisContext,
    ): AnalysisState {
        val child = visit(locals.child, data)
        val resolvedLocals = locals.locals.mapToSet {
            val resolution = data.environment.referenceOrNull(it)?.resolution
            (resolution as? Resolution.Instance)?.symbol ?: it
        }
        return child.instantiateLocals(resolvedLocals)
    }

    override fun visitRepeat(
        repeat: AccessTree.Repeat,
        data: AnalysisContext,
    ): AnalysisState = visit(repeat.child, data).repeat(repeat.location)

    override fun visitScope(
        scope: AccessTree.Scope,
        data: AnalysisContext,
    ): AnalysisState = visit(scope.child, data).scoped()

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: AnalysisContext,
    ): AnalysisState = seq.children.map { visit(it, data) }.foldM(AnalysisState::seq)

    private fun accessValues(
        values: List<LocatedValue>,
        type: AccessType,
        data: AnalysisContext,
    ): AnalysisState = AnalysisState.acs(resolveAccesses(values, data) { type })

    private fun accessValues(
        values: List<LocatedValue>,
        data: AnalysisContext,
    ): AnalysisState {
        val accesses = resolveAccesses(values, data) {
            if (it.symbol.classSemantics(context.session) != null) {
                AccessType.THREAD_SAFE
            } else {
                AccessType.UNKNOWN
            }
        }
        return AnalysisState.acs(accesses).seq(accessClosures(values, data))
    }

    private fun resolveAccesses(
        values: List<LocatedValue>,
        data: AnalysisContext,
        accessType: (Resolution.Instance) -> AccessType,
    ): Set<TrackedAccess> =
        values.mapNotNullToSet { located ->
            val value = located.value as? ArgumentValue.Value ?: return@mapNotNullToSet null
            val resolved = data.environment.dereference(value)
            val instance = resolved.resolution as? Resolution.Instance ?: return@mapNotNullToSet null
            if (instance.symbol.nonSynthetic() == null) return@mapNotNullToSet null
            TrackedAccess(
                access = InstanceAccess(instance.instance, accessType(instance)),
                trace =
                    AccessTrace(
                        location = located.location,
                        execution = data.execution,
                        bindings = resolved.bindings,
                    ),
            )
        }

    private fun accessClosures(
        values: List<LocatedValue>,
        data: AnalysisContext,
    ): AnalysisState {
        val trees = values
            .mapNotNull { located ->
                data.environment.closureOrNull(located.value)?.let { located to it }
            }.map { (located, closureBinding) ->
                val closure = closureBinding.resolution as Resolution.Closure
                val arguments = data.environment.resolveLambdaArguments(closure.bind(emptyList()))
                val environment = closure.definitionEnvironment.enter(arguments)
                val closureData = data
                    .withEnvironment(environment)
                    .enter(
                        ExecutionStep.ConservativelyExecutedClosure(
                            closureBindings = closureBinding.bindings,
                            location = located.location,
                        ),
                    )
                visit(closure.tree, closureData)
            }

        return trees.foldM(AnalysisState::seq)
    }

    private fun analyzeInvocation(
        body: AccessTree,
        environment: ResolutionEnvironment,
        location: Location,
        execution: ExecutionStep,
        data: AnalysisContext,
    ): AnalysisState {
        val invocationData = data
            .withEnvironment(environment)
            .enter(execution)
        return visit(body, invocationData)
            .prependCallSite(location)
            .instantiateDynamic()
    }

    private fun approximateRecursiveCall(siteId: CallSiteId): AnalysisState {
        context.session.mhpFindingsCollector.addWarning(
            key = "RECURSIVE_CALL_APPROXIMATED",
            detail = "${siteId.callee.callableId} at ${siteId.location}",
        )

        return AnalysisState.empty
    }

    data class AnalysisContext(
        val environment: ResolutionEnvironment,
        val execution: List<ExecutionStep> = emptyList(),
    ) {
        fun withEnvironment(environment: ResolutionEnvironment): AnalysisContext = copy(environment = environment)

        fun enter(step: ExecutionStep): AnalysisContext = copy(execution = execution + step)
    }
}
