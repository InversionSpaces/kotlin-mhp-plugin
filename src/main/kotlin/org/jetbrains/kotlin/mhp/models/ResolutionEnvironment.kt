package org.jetbrains.kotlin.mhp.models

interface ResolutionEnvironment {
    val hasClosures: Boolean

    fun referenceOrNull(symbol: ValueSymbol): Resolution.Value?

    fun closureOrNull(symbol: ValueSymbol): Resolution.Closure?
}

fun ResolutionEnvironment.closureOrNull(value: ArgumentValue): Resolution.Closure? =
    when (value) {
        is ArgumentValue.Tree -> Resolution.Closure(value.tree, value.parameters, this)
        is ArgumentValue.Value -> closureOrNull(value.symbol)

        is ArgumentValue.Irrelevant,
        is ArgumentValue.Unhandled,
        -> null
    }

fun ResolutionEnvironment.resolve(value: ArgumentValue): Resolution = closureOrNull(value) ?: dereference(value)

fun ResolutionEnvironment.resolve(arguments: CallArgumentMapping): ArgumentBindings =
    buildArgumentBindings {
        arguments.entries().forEach { (parameter, argument) ->
            put(parameter, resolve(argument.value), argument.source)
        }
    }

fun ResolutionEnvironment.dereference(symbol: ValueSymbol): Resolution.Value =
    referenceOrNull(symbol) ?: Resolution.Instance(ValueInstance.fromSymbol(symbol))

fun ResolutionEnvironment.dereference(instance: ValueInstance): Resolution.Value =
    when (instance) {
        is ValueInstance.Instantiated -> Resolution.Instance(instance)
        is ValueInstance.Uninstantiated -> dereference(instance.symbol)
    }

fun ResolutionEnvironment.dereference(value: ArgumentValue): Resolution.Value =
    when (value) {
        is ArgumentValue.Value -> dereference(value.symbol)

        is ArgumentValue.Tree,
        is ArgumentValue.Irrelevant,
        is ArgumentValue.Unhandled,
        -> Resolution.Opaque
    }

fun ResolutionEnvironment.resolve(scope: CoroutineScope): CoroutineScope =
    scope.mapInstance { instance ->
        instance.mapUninstantiated {
            val reference = dereference(it) as? Resolution.Instance ?: return CoroutineScope.Unknown
            if (reference.symbol == SyntheticValue.DefinedCoroutineScope) {
                return CoroutineScope.Current
            }

            reference.instance
        }
    }

fun ResolutionEnvironment.resolve(context: CoroutineContext): CoroutineContext =
    context.mapInstance { instance ->
        instance.mapUninstantiated {
            val reference = dereference(it) as? Resolution.Instance ?: return CoroutineContext.Unknown
            if (reference.symbol == SyntheticValue.InheritedCoroutineContext) {
                return CoroutineContext.Current
            }

            reference.instance
        }
    }
