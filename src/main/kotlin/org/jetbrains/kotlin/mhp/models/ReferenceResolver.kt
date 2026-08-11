package org.jetbrains.kotlin.mhp.models

/**
 * Rebinds value symbols to what they stand for. An unbound symbol keeps its identity,
 * so resolving is total and idempotent for callers.
 */
interface ReferenceResolver {
    fun referenceOrNull(symbol: ValueSymbol): Resolution.Value?
}

fun ReferenceResolver.dereference(symbol: ValueSymbol): Resolution.Value =
    referenceOrNull(symbol) ?: Resolution.Instance(ValueInstance.fromSymbol(symbol))

fun ReferenceResolver.dereference(instance: ValueInstance): Resolution.Value =
    when (instance) {
        is ValueInstance.Instantiated -> Resolution.Instance(instance)
        is ValueInstance.Uninstantiated -> dereference(instance.symbol)
    }

fun ReferenceResolver.dereference(value: ArgumentValue): Resolution.Value =
    when (value) {
        is ArgumentValue.Value -> dereference(value.instance)

        is ArgumentValue.Tree,
        is ArgumentValue.Irrelevant,
        is ArgumentValue.Unhandled,
            -> Resolution.Opaque
    }

fun ReferenceResolver.resolve(scope: CoroutineScope): CoroutineScope = scope.mapInstance { instance ->
    instance.mapUninstantiated {
        val reference = dereference(it) as? Resolution.Instance ?: return CoroutineScope.Unknown
        if (reference.symbol == SyntheticValue.DefinedCoroutineScope) {
            return CoroutineScope.Current
        }

        reference.instance
    }
}

fun ReferenceResolver.resolve(context: CoroutineContext): CoroutineContext = context.mapInstance { instance ->
    instance.mapUninstantiated {
        val reference = dereference(it) as? Resolution.Instance ?: return CoroutineContext.Unknown
        if (reference.symbol == SyntheticValue.InheritedCoroutineContext) {
            return CoroutineContext.Current
        }

        reference.instance
    }
}
