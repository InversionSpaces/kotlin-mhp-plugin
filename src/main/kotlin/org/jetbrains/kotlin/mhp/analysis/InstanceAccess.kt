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
import org.jetbrains.kotlin.mhp.models.prependToken
import org.jetbrains.kotlin.mhp.models.renameIteration

data class InstanceAccess<out I : ValueInstance>(
    val instance: I,
    val type: AccessType,
    val scope: CoroutineScope = CoroutineScope.Current,
    val context: CoroutineContext = CoroutineContext.Current,
) {
    val symbol: ValueSymbol get() = instance.symbol

    fun replaceCurrentScope(target: CoroutineScope): InstanceAccess<I> =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: CoroutineContext): InstanceAccess<I> =
        if (context == CoroutineContext.Current) copy(context = target) else this

    fun <S : ValueInstance> rebind(
        newInstance: S,
        newScope: CoroutineScope = scope,
        newContext: CoroutineContext = context,
    ): InstanceAccess<S> = InstanceAccess(
        instance = newInstance,
        type = type,
        scope = newScope,
        context = newContext,
    )

    fun prependToken(token: Token): InstanceAccess<I> =
        copy(
            instance = instance.prependToken(token),
            scope = scope.mapInstance { it.prependToken(token) },
            context = context.mapInstance { it.prependToken(token) },
        )

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): InstanceAccess<I> =
        copy(
            instance = instance.renameIteration(loop, from, to),
            scope = scope.mapInstance { it.renameIteration(loop, from, to) },
            context = context.mapInstance { it.renameIteration(loop, from, to) },
        )

    fun instantiateLocals(locals: Set<ValueSymbol>): InstanceAccess<ValueInstance> =
        mapInstances { inst ->
            inst.instantiate { symbol ->
                symbol.findRoot { it in locals } != null
            }
        }

    fun instantiateDynamic(): InstanceAccess<ValueInstance> =
        mapInstances { it.instantiate { s -> s is ExpressionValue } }

    private fun mapInstances(f: (ValueInstance) -> ValueInstance): InstanceAccess<ValueInstance> =
        InstanceAccess(
            instance = f(instance),
            type = type,
            scope = scope.mapInstance(f),
            context = context.mapInstance(f),
        )
}

data class TrackedAccess<out I : ValueInstance>(
    val access: InstanceAccess<I>,
    val trace: AccessTrace,
) {
    val symbol: ValueSymbol get() = access.symbol
    val type: AccessType get() = access.type
    val scope: CoroutineScope get() = access.scope
    val context: CoroutineContext get() = access.context

    fun replaceCurrentScope(target: CoroutineScope): TrackedAccess<I> =
        copy(access = access.replaceCurrentScope(target))

    fun replaceCurrentContext(target: CoroutineContext): TrackedAccess<I> =
        copy(access = access.replaceCurrentContext(target))

    fun prependToken(token: Token): TrackedAccess<I> = copy(access = access.prependToken(token))

    fun instantiateLocals(locals: Set<ValueSymbol>): TrackedAccess<ValueInstance> =
        TrackedAccess(access.instantiateLocals(locals), trace)

    fun instantiateDynamic(): TrackedAccess<ValueInstance> = TrackedAccess(access.instantiateDynamic(), trace)

    fun rebind(
        newInstance: ValueInstance,
        path: List<TraceStep>,
        newScope: CoroutineScope = access.scope,
        newContext: CoroutineContext = access.context,
    ): TrackedAccess<ValueInstance> = TrackedAccess(
        access = access.rebind(newInstance, newScope, newContext),
        trace = trace.prepend(path),
    )

    @Suppress("UNCHECKED_CAST") // Weak type system =(
    fun uninstantiatedOrNull(): TrackedAccess<ValueInstance.Uninstantiated>? =
        when (access.instance) {
            is ValueInstance.Uninstantiated -> this as TrackedAccess<ValueInstance.Uninstantiated>
            else -> null
        }

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): TrackedAccess<I> = copy(access = access.renameIteration(loop, from, to))

    fun reportingLocation(): Location.Source = trace.reportingLocation()
}
