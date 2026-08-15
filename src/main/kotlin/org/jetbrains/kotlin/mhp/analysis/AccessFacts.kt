package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.unionWith

internal sealed interface TraceAlternatives {
    fun forEach(action: (AccessTrace) -> Unit)

    data class Single(
        val trace: AccessTrace,
    ) : TraceAlternatives {
        override fun forEach(action: (AccessTrace) -> Unit) {
            action(trace)
        }
    }

    data class Prefix(
        val previous: List<TraceStep>,
        val child: TraceAlternatives,
    ) : TraceAlternatives {
        override fun forEach(action: (AccessTrace) -> Unit) {
            child.forEach { action(it.prepend(previous)) }
        }
    }

    data class Union(
        val left: TraceAlternatives,
        val right: TraceAlternatives,
    ) : TraceAlternatives {
        override fun forEach(action: (AccessTrace) -> Unit) {
            left.forEach(action)
            right.forEach(action)
        }
    }
}

internal fun TraceAlternatives.prepend(previous: List<TraceStep>): TraceAlternatives =
    if (previous.isEmpty()) this else TraceAlternatives.Prefix(previous, this)

internal fun TraceAlternatives.union(other: TraceAlternatives): TraceAlternatives = TraceAlternatives.Union(this, other)

internal data class AccessTransformation<out I : ValueInstance>(
    val access: InstanceAccess<I>,
    val tracePrefix: List<TraceStep>,
)

internal class AccessFacts<I : ValueInstance> private constructor(
    private val byAccess: Map<InstanceAccess<I>, TraceAlternatives>,
) {
    fun <R : ValueInstance> transform(transform: (InstanceAccess<I>) -> InstanceAccess<R>?): AccessFacts<R> =
        AccessFacts(
            buildMap(byAccess.size) {
                for ((access, traces) in byAccess) {
                    val transformed = transform(access) ?: continue
                    compute(transformed) { _, existing -> existing?.union(traces) ?: traces }
                }
            },
        )

    fun <R : ValueInstance> transformWithTrace(
        transform: (InstanceAccess<I>) -> AccessTransformation<R>?,
    ): AccessFacts<R> =
        AccessFacts(
            buildMap(byAccess.size) {
                for ((access, traces) in byAccess) {
                    val transformed = transform(access) ?: continue
                    val transformedTraces = traces.prepend(transformed.tracePrefix)
                    compute(transformed.access) { _, existing ->
                        existing?.union(transformedTraces) ?: transformedTraces
                    }
                }
            },
        )

    fun filterNot(predicate: (InstanceAccess<I>) -> Boolean): AccessFacts<I> =
        AccessFacts(
            byAccess.filterNot { predicate(it.key) },
        )

    fun union(other: AccessFacts<I>): AccessFacts<I> =
        AccessFacts(
            byAccess.unionWith(other.byAccess) { left, right -> left.union(right) },
        )

    fun crossProduct(other: AccessFacts<I>): MhpFacts<I> =
        MhpFacts.from(
            buildMap {
                for ((leftAccess, leftTraces) in byAccess) {
                    for ((rightAccess, rightTraces) in other.byAccess) {
                        val pair = AccessPair(leftAccess, rightAccess)
                        val product = leftTraces.product(rightTraces)
                        compute(pair) { _, existing ->
                            existing?.union(product) ?: product
                        }
                    }
                }
            },
        )

    companion object {
        fun <I : ValueInstance> empty(): AccessFacts<I> = AccessFacts(emptyMap())

        fun <I : ValueInstance> from(accesses: Set<TrackedAccess<I>>): AccessFacts<I> =
            AccessFacts(
                buildMap(accesses.size) {
                    for ((access, trace) in accesses) {
                        val alternative = TraceAlternatives.Single(trace)
                        compute(access) { _, existing -> existing?.union(alternative) ?: alternative }
                    }
                },
            )
    }
}
