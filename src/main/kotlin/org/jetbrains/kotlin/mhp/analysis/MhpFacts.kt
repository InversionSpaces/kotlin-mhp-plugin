package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.unionWith

internal data class AccessPair<I : ValueInstance>(
    val left: InstanceAccess<I>,
    val right: InstanceAccess<I>,
)

internal data class MhpFact<I : ValueInstance>(
    val left: InstanceAccess<I>,
    val right: InstanceAccess<I>,
    val alternatives: TracePairAlternatives,
)

internal sealed interface TracePairAlternatives : Sequence<Pair<AccessTrace, AccessTrace>> {
    data class Product(
        val left: TraceAlternatives,
        val right: TraceAlternatives,
    ) : TracePairAlternatives {
        override fun iterator(): Iterator<Pair<AccessTrace, AccessTrace>> =
            sequence {
                for (leftTrace in left) {
                    for (rightTrace in right) {
                        yield(leftTrace to rightTrace)
                    }
                }
            }.iterator()
    }

    data class Prefix(
        val left: List<TraceStep>,
        val right: List<TraceStep>,
        val child: TracePairAlternatives,
    ) : TracePairAlternatives {
        override fun iterator(): Iterator<Pair<AccessTrace, AccessTrace>> =
            child
                .map { (leftTrace, rightTrace) ->
                    leftTrace.prepend(left) to rightTrace.prepend(right)
                }.iterator()
    }

    data class Union(
        val left: TracePairAlternatives,
        val right: TracePairAlternatives,
    ) : TracePairAlternatives {
        override fun iterator(): Iterator<Pair<AccessTrace, AccessTrace>> = (left + right).iterator()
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
    val size: Int get() = byAccessPair.size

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

    fun asSequence(): Sequence<MhpFact<I>> =
        byAccessPair.asSequence().map { (pair, alternatives) ->
            MhpFact(
                left = pair.left,
                right = pair.right,
                alternatives = alternatives,
            )
        }

    companion object {
        fun <I : ValueInstance> empty(): MhpFacts<I> = MhpFacts(emptyMap())

        fun <I : ValueInstance> from(facts: Map<AccessPair<I>, TracePairAlternatives>): MhpFacts<I> = MhpFacts(facts)
    }
}
