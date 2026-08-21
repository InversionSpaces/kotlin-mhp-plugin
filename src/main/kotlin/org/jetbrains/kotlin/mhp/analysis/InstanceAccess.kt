package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ExpressionValue
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.LoopIteration
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.findRoot
import org.jetbrains.kotlin.mhp.models.mapInstance
import org.jetbrains.kotlin.mhp.models.prependToken

data class InstanceAccess<out Inst : ValueInstance>(
    val instance: Inst,
    val type: AccessType,
    val scope: CoroutineScope = CoroutineScope.Current,
    val context: CoroutineContext = CoroutineContext.Current,
) {
    val symbol: ValueSymbol get() = instance.symbol

    fun replaceCurrentScope(target: CoroutineScope): InstanceAccess<Inst> =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: CoroutineContext): InstanceAccess<Inst> =
        if (context == CoroutineContext.Current) copy(context = target) else this

    fun <NewInst : ValueInstance> rebind(
        newInstance: NewInst,
        newScope: CoroutineScope = scope,
        newContext: CoroutineContext = context,
    ): InstanceAccess<NewInst> =
        InstanceAccess(
            instance = newInstance,
            type = type,
            scope = newScope,
            context = newContext,
        )

    fun prependToken(token: Token): InstanceAccess<Inst> =
        copy(
            instance = instance.prependToken(token),
            scope = scope.mapInstance { it.prependToken(token) },
            context = context.mapInstance { it.prependToken(token) },
        )

    fun instantiateLocals(locals: Set<ValueSymbol>): InstanceAccess<ValueInstance> =
        mapInstances { inst ->
            inst.instantiateIf { symbol ->
                symbol.findRoot { it in locals } != null
            }
        }

    fun instantiateDynamic(): InstanceAccess<ValueInstance> =
        mapInstances { it.instantiateIf { s -> s is ExpressionValue } }

    private fun mapInstances(f: (ValueInstance) -> ValueInstance): InstanceAccess<ValueInstance> =
        InstanceAccess(
            instance = f(instance),
            type = type,
            scope = scope.mapInstance(f),
            context = context.mapInstance(f),
        )

    @Suppress("UNCHECKED_CAST")
    fun uninstantiatedOrNull(): InstanceAccess<ValueInstance.Uninstantiated>? =
        when (instance) {
            is ValueInstance.Uninstantiated -> this as InstanceAccess<ValueInstance.Uninstantiated>
            else -> null
        }
}

data class TrackedAccessF<out Inst : ValueInstance, out Iter>(
    val access: InstanceAccess<Inst>,
    val trace: AccessTraceF<Iter>,
) {
    val symbol: ValueSymbol get() = access.symbol
    val type: AccessType get() = access.type
    val scope: CoroutineScope get() = access.scope
    val context: CoroutineContext get() = access.context

    fun reportingLocation(): Location.Source = trace.reportingLocation()
}

internal typealias TemplateTrackedAccess<Inst> = TrackedAccessF<Inst, IterationSlot>

typealias TrackedAccess<Inst> = TrackedAccessF<Inst, LoopIteration>
