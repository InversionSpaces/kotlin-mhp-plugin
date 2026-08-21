package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.FunctionNames
import org.jetbrains.kotlin.mhp.analysis.AccessTraceTemplate
import org.jetbrains.kotlin.mhp.analysis.AccessTransformation
import org.jetbrains.kotlin.mhp.analysis.AnalysisState
import org.jetbrains.kotlin.mhp.analysis.BindingStep
import org.jetbrains.kotlin.mhp.analysis.InstanceAccess
import org.jetbrains.kotlin.mhp.analysis.IterationSlot
import org.jetbrains.kotlin.mhp.analysis.TemplateTrackedAccess
import org.jetbrains.kotlin.mhp.analysis.TraceF
import org.jetbrains.kotlin.mhp.analysis.TraceStep
import org.jetbrains.kotlin.mhp.analysis.TraceTemplate
import org.jetbrains.kotlin.mhp.analysis.branch
import org.jetbrains.kotlin.mhp.analysis.foldM
import org.jetbrains.kotlin.mhp.analysis.seq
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
import org.jetbrains.kotlin.mhp.models.isFunctionalArgument
import org.jetbrains.kotlin.mhp.models.mapInstanceOrUnknown
import org.jetbrains.kotlin.mhp.models.normalize
import org.jetbrains.kotlin.mhp.models.toArgumentSymbol
import org.jetbrains.kotlin.mhp.services.GeneralAnalysisState
import org.jetbrains.kotlin.mhp.services.TruncatedAnalysisState
import org.jetbrains.kotlin.mhp.services.analysisResultStorage
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector

class AnalysisVisitor(
    private val context: CheckerContext,
    private val accessBuildingVisitor: AccessBuildingVisitor,
) : AccessTree.Visitor<AnalysisVisitor.AnalysisContext, GeneralAnalysisState>() {
    private val activeCallSites = mutableSetOf<CallSiteId>()

    fun analyze(
        symbol: FirFunctionSymbol<*>,
        tree: AccessTree,
    ): GeneralAnalysisState =
        context.session.analysisResultStorage.getOrComputeTopLevel(
            symbol = symbol,
        ) {
            analyze(tree)
        }

    private fun analyze(tree: AccessTree): GeneralAnalysisState = visit(tree, AnalysisContext())

    override fun visitEmpty(data: AnalysisContext): GeneralAnalysisState = AnalysisState.empty()

    override fun visitAccess(
        access: AccessTree.Access,
        data: AnalysisContext,
    ): GeneralAnalysisState = accessValues(access.values, access.type, data)

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: AnalysisContext,
    ): GeneralAnalysisState = branch.children.map { visit(it, data) }.foldM { left, right -> left.branch(right) }

    override fun visitCall(
        call: AccessTree.Call,
        data: AnalysisContext,
    ): GeneralAnalysisState {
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
            val environment = resolveArguments(
                arguments = call.arguments,
                data = data,
                execution = execution,
                createBindingStep = BindingStep::FunctionArgument,
            ).withInheritedCoroutineContext(call)
            val invocationData = data.enter(execution, environment)

            val analysis = if (call.requiresRecursiveAnalysis()) {
                visit(callee, invocationData)
            } else {
                context.session.analysisResultStorage
                    .getOrComputeCall(
                        symbol = call.symbol,
                        onRecursiveCall = { approximateRecursiveCall(call.siteId) },
                    ) {
                        analyze(callee)
                    }.bindCachedInvocation(invocationData)
            }
            analysis.instantiateInvocation(call.location)
        } finally {
            activeCallSites.remove(call.siteId)
        }
    }

    private fun AccessTree.Call.requiresRecursiveAnalysis(): Boolean =
        arguments.values().any { it.value.isFunctionalArgument(context.session) }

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
    ): GeneralAnalysisState {
        val resolved = resolveContext(context.context, data.environment)
        return visit(context.child, data).contexted(resolved)
    }

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: AnalysisContext,
    ): GeneralAnalysisState {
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
            closureTrace = binding.trace,
            location = invokeLocation,
        )
        val arguments = resolveArguments(
            arguments = closure.bind(invoke.arguments),
            data = data,
            execution = execution,
            createBindingStep = BindingStep::LambdaArgument,
        )
        val environment = closure.definitionEnvironment.enter(arguments)
        val invocationData = data.enter(execution, environment)

        return visit(closure.tree, invocationData).instantiateInvocation(invoke.location)
    }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: AnalysisContext,
    ): GeneralAnalysisState {
        val context = resolveContext(launch.context, data.environment)
        val scope = resolveScope(launch.scope, data.environment)

        return visit(launch.child, data)
            .contexted(context)
            .launch(scope)
    }

    override fun visitLocals(
        locals: AccessTree.Locals,
        data: AnalysisContext,
    ): GeneralAnalysisState {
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
    ): GeneralAnalysisState {
        val slot = IterationSlot.fresh()
        val execution = TraceStep.Execution.LoopIteration(repeat.location, slot)
        return visit(repeat.child, data.enter(execution)).repeat(repeat.location, slot)
    }

    override fun visitScope(
        scope: AccessTree.Scope,
        data: AnalysisContext,
    ): GeneralAnalysisState = visit(scope.child, data).scoped()

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: AnalysisContext,
    ): GeneralAnalysisState = seq.children.map { visit(it, data) }.foldM { left, right -> left.seq(right) }

    private fun accessValues(
        values: List<LocatedValue>,
        type: AccessType,
        data: AnalysisContext,
    ): GeneralAnalysisState = AnalysisState.acs(resolveAccesses(values, data) { type })

    private fun accessValues(
        values: List<LocatedValue>,
        data: AnalysisContext,
    ): GeneralAnalysisState {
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
    ): Set<TemplateTrackedAccess<ValueInstance>> =
        values.mapNotNullToSet { located ->
            val value = located.value as? ArgumentValue.Value ?: return@mapNotNullToSet null
            val resolved = resolveSymbol(value.symbol, data).instanceOrNull()
                ?: return@mapNotNullToSet null
            val instance = resolved.resolution
            if (instance.symbol is SyntheticValue) return@mapNotNullToSet null
            val access = InstanceAccess(instance.instance, accessType(instance))
            val trace = AccessTraceTemplate(
                location = located.location,
                trace = resolved.trace,
            )
            TemplateTrackedAccess(access, trace)
        }

    private fun accessClosures(
        values: List<LocatedValue>,
        data: AnalysisContext,
    ): GeneralAnalysisState {
        val trees = values
            .mapNotNull { located ->
                resolveValue(located.value, data)
                    .closureOrNull()
                    ?.let { located to it }
            }.map { (located, closureBinding) ->
                val closure = closureBinding.resolution
                val execution = TraceStep.Execution.ConservativelyExecutedClosure(
                    closureTrace = closureBinding.trace,
                    location = located.location,
                )
                val closureData = data.enter(execution)
                val arguments = opaqueArguments(closure.parameters, closureData.execution)
                val environment = closure.definitionEnvironment.enter(arguments)
                visit(closure.tree, closureData.enter(environment))
            }

        return trees.foldM { left, right -> left.seq(right) }
    }

    private fun GeneralAnalysisState.instantiateInvocation(location: Location): GeneralAnalysisState =
        prependCallSite(location).instantiateDynamic()

    private fun TruncatedAnalysisState.bindCachedInvocation(data: AnalysisContext): GeneralAnalysisState =
        transformAccessesWithTrace(
            AccessTransformation.prefix { it.bindCachedAccess(data) },
        )

    private fun InstanceAccess<ValueInstance.Uninstantiated>.bindCachedAccess(
        data: AnalysisContext,
    ): AccessTransformation.Prefixed<ValueInstance>? {
        val binding = resolveSymbol(symbol, data).instanceOrNull() ?: return null
        val instance = binding.resolution.instance
        if (instance.symbol is SyntheticValue) return null

        return AccessTransformation.Prefixed(
            access = rebind(
                instance,
                resolveScope(scope, data.environment),
                resolveContext(context, data.environment),
            ),
            trace = binding.trace,
        )
    }

    private fun approximateRecursiveCall(siteId: CallSiteId): GeneralAnalysisState {
        context.session.mhpFindingsCollector.addWarning(
            key = "RECURSIVE_CALL_APPROXIMATED",
            detail = "${siteId.callee.callableId} at ${siteId.location}",
        )

        return AnalysisState.empty(wasApproximatedDueToRecursion = true)
    }

    data class AnalysisContext(
        val environment: ResolutionEnvironment = ArgumentBindings.empty,
        val execution: TraceTemplate = TraceTemplate(),
    ) {
        fun enter(environment: ResolutionEnvironment): AnalysisContext = copy(environment = environment)

        fun enter(step: TraceStep.Execution<IterationSlot>): AnalysisContext =
            copy(execution = TraceF(execution.steps + step))

        fun enter(
            step: TraceStep.Execution<IterationSlot>,
            environment: ResolutionEnvironment,
        ): AnalysisContext =
            copy(
                execution = TraceF(execution.steps + step),
                environment = environment,
            )
    }

    private fun freshBinding(
        symbol: ValueSymbol,
        execution: TraceTemplate,
    ): BoundResolution<Resolution.Instance> =
        BoundResolution(Resolution.Instance(ValueInstance.fromSymbol(symbol)), execution)

    private fun closureBinding(
        value: ArgumentValue.Tree,
        environment: ResolutionEnvironment,
        execution: TraceTemplate,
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

    private fun resolveInstance(
        instance: ValueInstance,
        environment: ResolutionEnvironment,
    ): ValueInstance? =
        when (instance) {
            is ValueInstance.Instantiated -> instance
            is ValueInstance.Uninstantiated -> {
                val binding = environment
                    .bindingOrNull(instance.symbol)
                    ?.instanceOrNull() ?: return null
                binding.resolution.instance
            }
        }

    private fun resolveScope(
        scope: CoroutineScope,
        environment: ResolutionEnvironment,
    ): CoroutineScope = scope.mapInstanceOrUnknown { resolveInstance(it, environment) }.normalize()

    private fun resolveContext(
        context: CoroutineContext,
        environment: ResolutionEnvironment,
    ): CoroutineContext = context.mapInstanceOrUnknown { resolveInstance(it, environment) }.normalize()

    private fun resolveArguments(
        arguments: CallArgumentMapping,
        data: AnalysisContext,
        execution: TraceStep.Execution<IterationSlot>,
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
        execution: TraceTemplate,
    ): ArgumentBindings =
        buildArgumentBindings {
            parameters.forEach { parameter ->
                put(parameter, BoundResolution(Resolution.Opaque, execution))
            }
        }
}
