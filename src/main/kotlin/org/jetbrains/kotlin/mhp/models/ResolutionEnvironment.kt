package org.jetbrains.kotlin.mhp.models

interface ResolutionEnvironment {
    fun bindingOrNull(symbol: ValueSymbol): BoundResolution?
}

fun ResolutionEnvironment.referenceOrNull(symbol: ValueSymbol): BoundResolution? =
    bindingOrNull(symbol)?.takeIf { it.resolution is Resolution.Value }

fun ResolutionEnvironment.closureOrNull(symbol: ValueSymbol): BoundResolution? =
    bindingOrNull(symbol)?.takeIf { it.resolution is Resolution.Closure }

fun ResolutionEnvironment.closureOrNull(value: ArgumentValue): BoundResolution? =
    when (value) {
        is ArgumentValue.Tree -> BoundResolution(Resolution.Closure(value.tree, value.parameters, this))
        is ArgumentValue.Value -> closureOrNull(value.symbol)

        is ArgumentValue.Irrelevant,
        is ArgumentValue.Unhandled,
        -> null
    }

fun ResolutionEnvironment.resolve(value: ArgumentValue): BoundResolution = closureOrNull(value) ?: dereference(value)

fun ResolutionEnvironment.resolveFunctionArguments(arguments: CallArgumentMapping): ArgumentBindings =
    resolveArguments(arguments) { parameter, location -> BindingStep.FunctionArgument(parameter, location) }

fun ResolutionEnvironment.resolveLambdaArguments(arguments: CallArgumentMapping): ArgumentBindings =
    resolveArguments(arguments) { parameter, location -> BindingStep.LambdaArgument(parameter, location) }

private fun ResolutionEnvironment.resolveArguments(
    arguments: CallArgumentMapping,
    createStep: (ParameterSymbol, Location.Source?) -> BindingStep,
): ArgumentBindings =
    buildArgumentBindings {
        arguments.entries().forEach { (parameter, argument) ->
            put(parameter, resolve(argument.value).through(createStep(parameter, argument.location)))
        }
    }

fun ResolutionEnvironment.dereference(symbol: ValueSymbol): BoundResolution =
    bindingOrNull(symbol) ?: BoundResolution(Resolution.Instance(ValueInstance.fromSymbol(symbol)))

fun ResolutionEnvironment.dereference(instance: ValueInstance): BoundResolution =
    when (instance) {
        is ValueInstance.Instantiated -> BoundResolution(Resolution.Instance(instance))
        is ValueInstance.Uninstantiated -> dereference(instance.symbol)
    }

fun ResolutionEnvironment.dereference(value: ArgumentValue): BoundResolution =
    when (value) {
        is ArgumentValue.Value -> dereference(value.symbol)

        is ArgumentValue.Tree,
        is ArgumentValue.Irrelevant,
        is ArgumentValue.Unhandled,
        -> BoundResolution(Resolution.Opaque)
    }

fun ResolutionEnvironment.resolve(scope: CoroutineScope): CoroutineScope =
    scope.mapInstance { instance ->
        val reference = dereference(instance).resolution as? Resolution.Instance ?: return CoroutineScope.Unknown
        if (reference.symbol == SyntheticValue.DefinedCoroutineScope) {
            return CoroutineScope.Current
        }

        reference.instance
    }

fun ResolutionEnvironment.resolve(context: CoroutineContext): CoroutineContext =
    context.mapInstance { instance ->
        val reference = dereference(instance).resolution as? Resolution.Instance ?: return CoroutineContext.Unknown
        if (reference.symbol == SyntheticValue.InheritedCoroutineContext) {
            return CoroutineContext.Current
        }

        reference.instance
    }
