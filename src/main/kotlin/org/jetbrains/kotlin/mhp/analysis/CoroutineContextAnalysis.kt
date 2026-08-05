package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.mhp.PropertyNames
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.name.CallableId

fun CoroutineContext.confinedContext(session: FirSession): CoroutineContext? =
    resolveContext(session)?.takeIf(ResolvedCoroutineContext::isConfined)?.identity

fun CoroutineContext.contextIdentity(session: FirSession): CoroutineContext? =
    resolveContext(session)?.identity

// TODO: Consider refactoring, a pretty hacky approach
private fun CoroutineContext.resolveContext(session: FirSession): ResolvedCoroutineContext? =
    when (this) {
        is CoroutineContext.Dynamic -> ResolvedCoroutineContext(this, expression)
        is CoroutineContext.Fresh ->
            origin.resolveContext(session)?.mapIdentity {
                CoroutineContext.Fresh(it)
            }

        is CoroutineContext.Reference -> symbol.resolveContext(session)
        CoroutineContext.Current,
        CoroutineContext.Unknown,
            -> null
    }

private data class ResolvedCoroutineContext(
    val identity: CoroutineContext,
    val expression: FirExpression?,
) {
    fun isConfined(): Boolean = expression?.isConfinedCoroutineContext() ?: true

    fun mapIdentity(f: (CoroutineContext) -> CoroutineContext): ResolvedCoroutineContext =
        copy(identity = f(identity))
}

private fun ValueSymbol.resolveContext(
    session: FirSession,
): ResolvedCoroutineContext? =
    PropertyChainResolver(
        stoppingProperties = setOf(PropertyNames.mainDispatcher),
        forwardingProperties = setOf(PropertyNames.immediateDispatcher),
    ).resolve(this)?.toResolvedContext(session)

data class PropertyChainResult(
    val owner: FirPropertySymbol,
    val reference: ValueSymbol.Property? = null,
    val expression: FirExpression? = null,
)

private fun PropertyChainResult.toResolvedContext(session: FirSession): ResolvedCoroutineContext? {
    if (expression != null && !expression.isDynamicCoroutineContext(session)) return null
    val identity = CoroutineContext.Reference(reference ?: ValueSymbol.rootProperty(owner))
    return ResolvedCoroutineContext(identity, expression)
}

private class PropertyChainResolver(
    private val stoppingProperties: Set<CallableId>,
    private val forwardingProperties: Set<CallableId>,
) {
    private val visiting = mutableSetOf<FirPropertySymbol>()

    fun resolve(value: ValueSymbol): PropertyChainResult? =
        (value as? ValueSymbol.Property)?.let {
            resolveProperty(it.symbol, it) {
                it.root?.let(::resolve)
            }
        }

    private fun resolve(expression: FirExpression): PropertyChainResult? {
        val propertyAccess = expression as? FirPropertyAccessExpression ?: return null
        val propertySymbol = propertyAccess.toResolvedCallableSymbol() as? FirPropertySymbol ?: return null

        return resolveProperty(propertySymbol) {
            propertyAccess.dispatchReceiver?.let(::resolve)
        }
    }

    private fun resolveInitializer(
        property: FirPropertySymbol,
        reference: ValueSymbol.Property? = null,
    ): PropertyChainResult? {
        if (!property.isVal) return null
        val initializer = property.resolvedInitializer ?: return null
        if (initializer is FirPropertyAccessExpression) return resolve(initializer)

        return PropertyChainResult(property, reference, initializer)
    }

    private inline fun resolveProperty(
        property: FirPropertySymbol,
        reference: ValueSymbol.Property? = null,
        resolveRoot: () -> PropertyChainResult?,
    ): PropertyChainResult? {
        if (!visiting.add(property)) return null

        return try {
            when (property.callableId) {
                in stoppingProperties -> PropertyChainResult(property)
                in forwardingProperties -> resolveRoot()
                else -> resolveInitializer(property, reference)
            }
        } finally {
            visiting.remove(property)
        }
    }
}
