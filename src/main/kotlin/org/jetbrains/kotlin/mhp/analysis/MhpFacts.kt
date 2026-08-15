package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.unionWith

internal data class AccessPair<I : ValueInstance>(
    val left: InstanceAccess<I>,
    val right: InstanceAccess<I>,
)

internal sealed interface TracePairAlternatives {
    fun forEach(action: (AccessTrace, AccessTrace) -> Unit)

    data class Product(
        val left: TraceAlternatives,
        val right: TraceAlternatives,
    ) : TracePairAlternatives {
        override fun forEach(action: (AccessTrace, AccessTrace) -> Unit) {
            left.forEach { leftTrace ->
                right.forEach { rightTrace -> action(leftTrace, rightTrace) }
            }
        }
    }

    data class Prefix(
        val left: List<TraceStep>,
        val right: List<TraceStep>,
        val child: TracePairAlternatives,
    ) : TracePairAlternatives {
        override fun forEach(action: (AccessTrace, AccessTrace) -> Unit) {
            child.forEach { leftTrace, rightTrace ->
                action(leftTrace.prepend(left), rightTrace.prepend(right))
            }
        }
    }

    data class Union(
        val left: TracePairAlternatives,
        val right: TracePairAlternatives,
    ) : TracePairAlternatives {
        override fun forEach(action: (AccessTrace, AccessTrace) -> Unit) {
            left.forEach(action)
            right.forEach(action)
        }
    }
}

internal fun TraceAlternatives.product(other: TraceAlternatives): TracePairAlternatives =
    TracePairAlternatives.Product(this, other)

internal fun TracePairAlternatives.prepend(
    left: List<TraceStep>,
    right: List<TraceStep>,
): TracePairAlternatives =
    if (left.isEmpty() && right.isEmpty()) this else TracePairAlternatives.Prefix(left, right, this)

internal fun TracePairAlternatives.union(other: TracePairAlternatives): TracePairAlternatives =
    TracePairAlternatives.Union(this, other)

internal class MhpFacts<I : ValueInstance> private constructor(
    private val byAccessPair: Map<AccessPair<I>, TracePairAlternatives>,
) {
    fun <R : ValueInstance> transform(transform: (InstanceAccess<I>) -> InstanceAccess<R>?): MhpFacts<R> =
        MhpFacts(
            buildMap(byAccessPair.size) {
                for ((pair, traces) in byAccessPair) {
                    val left = transform(pair.left) ?: continue
                    val right = transform(pair.right) ?: continue
                    val transformedPair = AccessPair(left, right)
                    compute(transformedPair) { _, existing -> existing?.union(traces) ?: traces }
                }
            },
        )

    fun <R : ValueInstance> transformWithTrace(
        transform: (InstanceAccess<I>) -> AccessTransformation<R>?,
    ): MhpFacts<R> =
        MhpFacts(
            buildMap(byAccessPair.size) {
                for ((pair, traces) in byAccessPair) {
                    val left = transform(pair.left) ?: continue
                    val right = transform(pair.right) ?: continue
                    val transformedTraces = traces.prepend(left.tracePrefix, right.tracePrefix)
                    val transformedPair = AccessPair(left.access, right.access)
                    compute(transformedPair) { _, existing ->
                        existing?.union(transformedTraces) ?: transformedTraces
                    }
                }
            },
        )

    fun union(other: MhpFacts<I>): MhpFacts<I> =
        MhpFacts(
            byAccessPair.unionWith(other.byAccessPair) { left, right -> left.union(right) },
        )

    fun expand(
        predicate: (InstanceAccess<I>, InstanceAccess<I>) -> Boolean,
    ): Set<Pair<TrackedAccess<I>, TrackedAccess<I>>> =
        buildSet {
            for ((pair, traces) in byAccessPair) {
                if (!predicate(pair.left, pair.right)) continue
                traces.forEach { leftTrace, rightTrace ->
                    add(TrackedAccess(pair.left, leftTrace) to TrackedAccess(pair.right, rightTrace))
                }
            }
        }

    companion object {
        fun <I : ValueInstance> empty(): MhpFacts<I> = MhpFacts(emptyMap())

        fun <I : ValueInstance> from(facts: Map<AccessPair<I>, TracePairAlternatives>): MhpFacts<I> = MhpFacts(facts)
    }
}
