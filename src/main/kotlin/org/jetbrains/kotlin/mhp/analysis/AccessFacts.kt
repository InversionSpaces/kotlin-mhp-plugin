package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.unionWith

internal class AccessFacts<Inst : ValueInstance> private constructor(
    private val byAccess: Map<InstanceAccess<Inst>, TraceAlternatives>,
) {
    fun <NewInst : ValueInstance> transform(
        transform: (InstanceAccess<Inst>) -> InstanceAccess<NewInst>?,
    ): AccessFacts<NewInst> =
        AccessFacts(
            buildMap(byAccess.size) {
                for ((access, traces) in byAccess) {
                    val transformed = transform(access) ?: continue
                    compute(transformed) { _, existing -> existing?.union(traces) ?: traces }
                }
            },
        )

    fun <NewInst : ValueInstance> transformWithTrace(
        transformation: AccessTransformation<Inst, NewInst>,
    ): AccessFacts<NewInst> =
        AccessFacts(
            buildMap(byAccess.size) {
                for ((access, traces) in byAccess) {
                    val (transformedAccess, transformedTraces) = transformation.applyTo(access, traces) ?: continue
                    compute(transformedAccess) { _, existing ->
                        existing?.union(transformedTraces) ?: transformedTraces
                    }
                }
            },
        )

    fun filterNot(predicate: (InstanceAccess<Inst>) -> Boolean): AccessFacts<Inst> =
        AccessFacts(
            byAccess.filterNot { predicate(it.key) },
        )

    fun union(other: AccessFacts<Inst>): AccessFacts<Inst> =
        AccessFacts(
            byAccess.unionWith(other.byAccess) { left, right -> left.union(right) },
        )

    fun crossProduct(other: AccessFacts<Inst>): MhpFacts<Inst> =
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
        fun <Inst : ValueInstance> empty(): AccessFacts<Inst> = AccessFacts(emptyMap())

        fun <Inst : ValueInstance> from(accesses: Set<TemplateTrackedAccess<Inst>>): AccessFacts<Inst> =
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
