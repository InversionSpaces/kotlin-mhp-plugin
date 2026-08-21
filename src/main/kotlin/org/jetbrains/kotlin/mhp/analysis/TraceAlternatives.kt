package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.LoopIteration

internal sealed interface TraceAlternatives : Sequence<AccessTrace> {
    override fun iterator(): Iterator<AccessTrace> = resolve(TraceMaterialization()).iterator()

    data class Single(
        val trace: AccessTraceTemplate,
    ) : TraceAlternatives

    data class Prefix(
        val previous: TraceTemplate,
        val child: TraceAlternatives,
    ) : TraceAlternatives

    data class Iteration(
        val slot: IterationSlot,
        val iteration: LoopIteration,
        val child: TraceAlternatives,
    ) : TraceAlternatives

    data class Union(
        val left: TraceAlternatives,
        val right: TraceAlternatives,
    ) : TraceAlternatives
}

internal sealed interface TracePairAlternatives : Sequence<Pair<AccessTrace, AccessTrace>> {
    override fun iterator(): Iterator<Pair<AccessTrace, AccessTrace>> =
        resolve(TraceMaterialization(), TraceMaterialization()).iterator()

    data class Product(
        val left: TraceAlternatives,
        val right: TraceAlternatives,
    ) : TracePairAlternatives

    data class Prefix(
        val left: TraceTemplate,
        val right: TraceTemplate,
        val child: TracePairAlternatives,
    ) : TracePairAlternatives

    data class Iteration(
        val slot: IterationSlot,
        val iteration: LoopIteration,
        val child: TracePairAlternatives,
    ) : TracePairAlternatives

    data class Union(
        val left: TracePairAlternatives,
        val right: TracePairAlternatives,
    ) : TracePairAlternatives
}

internal fun TraceAlternatives.union(other: TraceAlternatives): TraceAlternatives = TraceAlternatives.Union(this, other)

internal fun TraceAlternatives.product(other: TraceAlternatives): TracePairAlternatives =
    TracePairAlternatives.Product(this, other)

internal fun TracePairAlternatives.union(other: TracePairAlternatives): TracePairAlternatives =
    TracePairAlternatives.Union(this, other)

private fun TraceAlternatives.resolve(materialization: TraceMaterialization): Sequence<AccessTrace> =
    when (this) {
        is TraceAlternatives.Single -> sequenceOf(materialization.materialize(trace))
        is TraceAlternatives.Prefix -> child.resolve(materialization.prepend(previous))
        is TraceAlternatives.Iteration -> child.resolve(materialization.iteration(slot, iteration))
        is TraceAlternatives.Union -> left.resolve(materialization) + right.resolve(materialization)
    }

private fun TracePairAlternatives.resolve(
    leftMaterialization: TraceMaterialization,
    rightMaterialization: TraceMaterialization,
): Sequence<Pair<AccessTrace, AccessTrace>> =
    when (this) {
        is TracePairAlternatives.Product ->
            sequence {
                for (leftTrace in left.resolve(leftMaterialization)) {
                    for (rightTrace in right.resolve(rightMaterialization)) {
                        yield(leftTrace to rightTrace)
                    }
                }
            }

        is TracePairAlternatives.Prefix ->
            child.resolve(
                leftMaterialization = leftMaterialization.prepend(left),
                rightMaterialization = rightMaterialization.prepend(right),
            )

        is TracePairAlternatives.Iteration ->
            child.resolve(
                leftMaterialization = leftMaterialization.iteration(slot, iteration),
                rightMaterialization = rightMaterialization.iteration(slot, iteration),
            )

        is TracePairAlternatives.Union ->
            left.resolve(leftMaterialization, rightMaterialization) +
                right.resolve(leftMaterialization, rightMaterialization)
    }
