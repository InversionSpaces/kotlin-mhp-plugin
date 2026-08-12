package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ExpressionValue
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.findRoot
import org.jetbrains.kotlin.mhp.models.mapInstance

data class InstanceAccess(
    val instance: ValueInstance,
    val type: AccessType,
    val scope: CoroutineScope = CoroutineScope.Current,
    val context: CoroutineContext = CoroutineContext.Current,
) {
    val symbol: ValueSymbol get() = instance.symbol

    fun replaceCurrentScope(target: CoroutineScope): InstanceAccess =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: CoroutineContext): InstanceAccess =
        if (context == CoroutineContext.Current) copy(context = target) else this

    fun prependToken(token: Token): InstanceAccess =
        copy(
            instance = instance.prependToken(token),
            scope = scope.mapInstance { it.prependToken(token) },
            context = context.mapInstance { it.prependToken(token) },
        )

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): InstanceAccess =
        copy(
            instance = instance.renameIteration(loop, from, to),
            scope = scope.mapInstance { it.renameIteration(loop, from, to) },
            context = context.mapInstance { it.renameIteration(loop, from, to) },
        )

    fun instantiateLocals(locals: Set<ValueSymbol>): InstanceAccess =
        mapInstances { inst ->
            inst.instantiate { symbol ->
                symbol.findRoot { it in locals } != null
            }
        }

    fun instantiateDynamic(): InstanceAccess = mapInstances { it.instantiate { s -> s is ExpressionValue } }

    private fun mapInstances(f: (ValueInstance) -> ValueInstance): InstanceAccess =
        copy(
            instance = f(instance),
            scope = scope.mapInstance(f),
            context = context.mapInstance(f),
        )
}

data class TrackedAccess(
    val access: InstanceAccess,
    val trace: AccessTrace,
) {
    val symbol: ValueSymbol get() = access.symbol
    val type: AccessType get() = access.type
    val scope: CoroutineScope get() = access.scope
    val context: CoroutineContext get() = access.context

    fun replaceCurrentScope(target: CoroutineScope): TrackedAccess = copy(access = access.replaceCurrentScope(target))

    fun replaceCurrentContext(target: CoroutineContext): TrackedAccess =
        copy(access = access.replaceCurrentContext(target))

    fun prependToken(token: Token): TrackedAccess = copy(access = access.prependToken(token))

    fun instantiateLocals(locals: Set<ValueSymbol>): TrackedAccess = copy(access = access.instantiateLocals(locals))

    fun instantiateDynamic(): TrackedAccess = copy(access = access.instantiateDynamic())

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): TrackedAccess = copy(access = access.renameIteration(loop, from, to))

    fun reportingLocation(): Location.Source = trace.reportingLocation()
}
