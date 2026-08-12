package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.mhp.FunctionNames
import org.jetbrains.kotlin.mhp.analysis.AccessTrace
import org.jetbrains.kotlin.mhp.analysis.AnalysisState
import org.jetbrains.kotlin.mhp.analysis.BindingStep
import org.jetbrains.kotlin.mhp.analysis.InstanceAccess
import org.jetbrains.kotlin.mhp.analysis.TraceStep
import org.jetbrains.kotlin.mhp.analysis.TrackedAccess
import org.jetbrains.kotlin.mhp.analysis.foldM
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.mapToSet
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.ArgumentBindings
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.BoundResolution
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.CallSiteId
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.LocatedValue
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.ParameterSymbol
import org.jetbrains.kotlin.mhp.models.Resolution
import org.jetbrains.kotlin.mhp.models.ResolutionEnvironment
import org.jetbrains.kotlin.mhp.models.SyntheticValue
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.buildArgumentBindings
import org.jetbrains.kotlin.mhp.models.classSemantics
import org.jetbrains.kotlin.mhp.models.enter
import org.jetbrains.kotlin.mhp.models.nonSynthetic
import org.jetbrains.kotlin.mhp.models.toArgumentSymbol
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector

class AnalysisVisitor(
    private val context: CheckerContext,
    private val accessBuildingVisitor: AccessBuildingVisitor,
) : AccessTree.Visitor<AnalysisVisitor.AnalysisContext, AnalysisState>() {
    private val activeCallSites = mutableSetOf<CallSiteId>()

    fun analyze(tree: AccessTree): AnalysisState = visit(tree, AnalysisContext())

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
        val execution = TraceStep.Execution.FunctionCall(
            callSite = call.siteId,
        )

        val callee = accessBuildingVisitor.getAccessTree(call.symbol)
        if (callee == null) {
            val values = call.arguments.values()
            val ctx = data.enter(execution)

            return accessValues(values, ctx)
        }

        if (!activeCallSites.add(call.siteId)) {
            return approximateRecursiveCall(call.siteId)
        }

        return try {
            val arguments = resolveArguments(
                arguments = call.arguments,
                data = data,
                execution = execution,
                createBindingStep = BindingStep::FunctionArgument,
            )
            val environment = arguments.withInheritedCoroutineContext(call)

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
        val resolved = resolveCoroutineContext(context.context, data.environment)
        return visit(context.child, data).contexted(resolved)
    }

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: AnalysisContext,
    ): AnalysisState {
        val invokeLocation = invoke.location as? Location.Source
        val binding = resolveSymbol(invoke.symbol, data)
        val closure = when (binding.resolution) {
            is Resolution.Instance -> {
                val self = LocatedValue(ArgumentValue.Value(invoke.symbol), invokeLocation)

                return accessValues(listOf(self) + invoke.arguments, data)
            }

            is Resolution.Opaque -> {
                return accessValues(invoke.arguments, data)
            }

            is Resolution.Closure -> binding.resolution
        }

        val execution = TraceStep.Execution.LambdaExpansion(
            closurePath = binding.path,
            location = invokeLocation,
        )
        val arguments = resolveArguments(
            arguments = closure.bind(invoke.arguments),
            data = data,
            execution = execution,
            createBindingStep = BindingStep::LambdaArgument,
        )
        val environment = closure.definitionEnvironment.enter(arguments)

        return analyzeInvocation(
            body = closure.tree,
            environment = environment,
            location = invoke.location,
            execution = execution,
            data = data,
        )
    }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: AnalysisContext,
    ): AnalysisState {
        val context = resolveCoroutineContext(launch.context, data.environment)
        val scope = resolveCoroutineScope(launch.scope, data.environment)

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
            resolveSymbol(it, data)
                .instanceOrNull()
                ?.resolution
                ?.symbol
                ?: it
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
            val resolved = resolveSymbol(value.symbol, data).instanceOrNull()
                ?: return@mapNotNullToSet null
            val instance = resolved.resolution
            if (instance.symbol.nonSynthetic() == null) return@mapNotNullToSet null
            val access = InstanceAccess(instance.instance, accessType(instance))
            val trace = AccessTrace(
                location = located.location,
                path = resolved.path,
            )
            TrackedAccess(access, trace)
        }

    private fun accessClosures(
        values: List<LocatedValue>,
        data: AnalysisContext,
    ): AnalysisState {
        val trees = values
            .mapNotNull { located ->
                resolveValue(located.value, data)
                    .closureOrNull()
                    ?.let { located to it }
            }.map { (located, closureBinding) ->
                val closure = closureBinding.resolution
                val execution = TraceStep.Execution.ConservativelyExecutedClosure(
                    closurePath = closureBinding.path,
                    location = located.location,
                )
                val closureData = data.enter(execution)
                val arguments = opaqueArguments(closure.parameters, closureData.execution)
                val environment = closure.definitionEnvironment.enter(arguments)
                visit(closure.tree, closureData.withEnvironment(environment))
            }

        return trees.foldM(AnalysisState::seq)
    }

    private fun analyzeInvocation(
        body: AccessTree,
        environment: ResolutionEnvironment,
        location: Location,
        execution: TraceStep.Execution,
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
        val environment: ResolutionEnvironment = ArgumentBindings.empty,
        val execution: List<TraceStep.Execution> = emptyList(),
    ) {
        fun withEnvironment(environment: ResolutionEnvironment): AnalysisContext = copy(environment = environment)

        fun enter(step: TraceStep.Execution): AnalysisContext = copy(execution = execution + step)
    }

    private fun freshBinding(
        symbol: ValueSymbol,
        execution: List<TraceStep.Execution>,
    ): BoundResolution<Resolution.Instance> =
        BoundResolution(Resolution.Instance(ValueInstance.fromSymbol(symbol)), execution)

    private fun closureBinding(
        value: ArgumentValue.Tree,
        environment: ResolutionEnvironment,
        execution: List<TraceStep.Execution>,
    ): BoundResolution<Resolution.Closure> =
        BoundResolution(Resolution.Closure(value.tree, value.parameters, environment), execution)

    private fun resolveSymbol(
        symbol: ValueSymbol,
        data: AnalysisContext,
    ): BoundResolution<Resolution> =
        data.environment
            .bindingOrNull(symbol)
            ?.continueAlong(data.execution)
            ?: freshBinding(symbol, data.execution)

    private fun resolveValue(
        value: ArgumentValue,
        data: AnalysisContext,
    ): BoundResolution<Resolution> =
        when (value) {
            is ArgumentValue.Tree -> closureBinding(value, data.environment, data.execution)
            is ArgumentValue.Value -> resolveSymbol(value.symbol, data)

            is ArgumentValue.Irrelevant,
            is ArgumentValue.Unhandled,
            -> BoundResolution(Resolution.Opaque, data.execution)
        }

    private fun resolveArguments(
        arguments: CallArgumentMapping,
        data: AnalysisContext,
        execution: TraceStep.Execution,
        createBindingStep: (ParameterSymbol, Location.Source?) -> BindingStep,
    ): ArgumentBindings =
        buildArgumentBindings {
            arguments.entries().forEach { (parameter, argument) ->
                val resolution = resolveValue(argument.value, data)
                val binding = createBindingStep(parameter, argument.location)
                val boundResolution = resolution.through(execution, binding)
                put(parameter, boundResolution)
            }
        }

    private fun opaqueArguments(
        parameters: List<ParameterSymbol>,
        execution: List<TraceStep.Execution>,
    ): ArgumentBindings =
        buildArgumentBindings {
            parameters.forEach { parameter ->
                put(parameter, BoundResolution(Resolution.Opaque, execution))
            }
        }

    private fun resolveInstance(
        instance: ValueInstance,
        environment: ResolutionEnvironment,
    ): ValueInstance? =
        when (instance) {
            is ValueInstance.Instantiated -> instance
            is ValueInstance.Uninstantiated ->
                environment
                    .bindingOrNull(instance.symbol)
                    ?.instanceOrNull()
                    ?.resolution
                    ?.instance ?: instance
        }

    private fun resolveCoroutineScope(
        scope: CoroutineScope,
        environment: ResolutionEnvironment,
    ): CoroutineScope =
        when (scope) {
            CoroutineScope.Current,
            CoroutineScope.Unknown,
            -> scope

            is CoroutineScope.Reference -> {
                val instance = resolveInstance(scope.instance, environment) ?: return CoroutineScope.Unknown
                if (instance.symbol == SyntheticValue.DefinedCoroutineScope) {
                    CoroutineScope.Current
                } else {
                    CoroutineScope.Reference(instance)
                }
            }
        }

    private fun resolveCoroutineContext(
        context: CoroutineContext,
        environment: ResolutionEnvironment,
    ): CoroutineContext =
        when (context) {
            CoroutineContext.Current,
            CoroutineContext.Unknown,
            -> context

            is CoroutineContext.Reference -> {
                val instance = resolveInstance(context.instance, environment)
                    ?: return CoroutineContext.Unknown
                if (instance.symbol == SyntheticValue.InheritedCoroutineContext) {
                    CoroutineContext.Current
                } else {
                    CoroutineContext.Reference(instance)
                }
            }
        }
}
