package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.unionWith

internal data class AccessPair<Inst : ValueInstance>(
    val left: InstanceAccess<Inst>,
    val right: InstanceAccess<Inst>,
)

internal data class MhpFact<Inst : ValueInstance>(
    val pair: AccessPair<Inst>,
    val alternatives: TracePairAlternatives,
)

internal class MhpFacts<Inst : ValueInstance> private constructor(
    private val byAccessPair: Map<AccessPair<Inst>, TracePairAlternatives>,
) {
    val size: Int get() = byAccessPair.size

    fun <NewInst : ValueInstance> transform(
        transform: (InstanceAccess<Inst>) -> InstanceAccess<NewInst>?,
    ): MhpFacts<NewInst> =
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

    fun <NewInst : ValueInstance> transformWithTrace(
        transformation: AccessTransformation<Inst, NewInst>,
    ): MhpFacts<NewInst> =
        MhpFacts(
            buildMap(byAccessPair.size) {
                for ((pair, traces) in byAccessPair) {
                    val (transformedPair, transformedTraces) = transformation.applyTo(pair, traces) ?: continue
                    compute(transformedPair) { _, existing ->
                        existing?.union(transformedTraces) ?: transformedTraces
                    }
                }
            },
        )

    fun union(other: MhpFacts<Inst>): MhpFacts<Inst> =
        MhpFacts(
            byAccessPair.unionWith(other.byAccessPair) { left, right -> left.union(right) },
        )

    fun asSequence(): Sequence<MhpFact<Inst>> =
        byAccessPair.asSequence().map { (pair, alternatives) ->
            MhpFact(
                pair = pair,
                alternatives = alternatives,
            )
        }

    companion object {
        fun <Inst : ValueInstance> empty(): MhpFacts<Inst> = MhpFacts(emptyMap())

        fun <Inst : ValueInstance> from(facts: Map<AccessPair<Inst>, TracePairAlternatives>): MhpFacts<Inst> =
            MhpFacts(facts)
    }
}
