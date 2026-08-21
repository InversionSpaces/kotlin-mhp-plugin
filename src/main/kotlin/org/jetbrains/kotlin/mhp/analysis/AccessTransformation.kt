package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.memoized
import org.jetbrains.kotlin.mhp.models.LoopIteration
import org.jetbrains.kotlin.mhp.models.ValueInstance

/**
 * Couples access and trace rewrites so all fact sets reuse the same cached result.
 * Typed trace data permits distinct prefixes but keeps one iteration shared by the whole transformation.
 */
internal abstract class AccessTransformation<Inst : ValueInstance, NewInst : ValueInstance> private constructor() {
    abstract fun applyTo(
        access: InstanceAccess<Inst>,
        traces: TraceAlternatives,
    ): Pair<InstanceAccess<NewInst>, TraceAlternatives>?

    abstract fun applyTo(
        pair: AccessPair<Inst>,
        traces: TracePairAlternatives,
    ): Pair<AccessPair<NewInst>, TracePairAlternatives>?

    data class Prefixed<out Inst : ValueInstance>(
        val access: InstanceAccess<Inst>,
        val trace: TraceTemplate,
    )

    companion object {
        fun <Inst : ValueInstance, NewInst : ValueInstance> prefix(
            transform: (InstanceAccess<Inst>) -> Prefixed<NewInst>?,
        ): AccessTransformation<Inst, NewInst> =
            create(TraceTransformation.Prefix) { access ->
                transform(access)?.let { TransformationResult(it.access, it.trace) }
            }

        fun <Inst : ValueInstance, NewInst : ValueInstance> iteration(
            slot: IterationSlot,
            iteration: LoopIteration,
            transform: (InstanceAccess<Inst>) -> InstanceAccess<NewInst>?,
        ): AccessTransformation<Inst, NewInst> =
            create(TraceTransformation.Iteration(slot, iteration)) { access ->
                transform(access)?.let { TransformationResult(it, Unit) }
            }

        private fun <Inst : ValueInstance, NewInst : ValueInstance, TraceData> create(
            traceTransformation: TraceTransformation<TraceData>,
            transform: (InstanceAccess<Inst>) -> TransformationResult<NewInst, TraceData>?,
        ): AccessTransformation<Inst, NewInst> {
            val transformCached = transform.memoized()
            return object : AccessTransformation<Inst, NewInst>() {
                override fun applyTo(
                    access: InstanceAccess<Inst>,
                    traces: TraceAlternatives,
                ): Pair<InstanceAccess<NewInst>, TraceAlternatives>? {
                    val transformed = transformCached(access) ?: return null
                    return transformed.access to traceTransformation.applyTo(traces, transformed.traceData)
                }

                override fun applyTo(
                    pair: AccessPair<Inst>,
                    traces: TracePairAlternatives,
                ): Pair<AccessPair<NewInst>, TracePairAlternatives>? {
                    val left = transformCached(pair.left) ?: return null
                    val right = transformCached(pair.right) ?: return null
                    val transformedTraces = traceTransformation.applyTo(traces, left.traceData, right.traceData)
                    return AccessPair(left.access, right.access) to transformedTraces
                }
            }
        }
    }

    private data class TransformationResult<out Inst : ValueInstance, out TraceData>(
        val access: InstanceAccess<Inst>,
        val traceData: TraceData,
    )

    private sealed interface TraceTransformation<TraceData> {
        fun applyTo(
            traces: TraceAlternatives,
            data: TraceData,
        ): TraceAlternatives

        fun applyTo(
            traces: TracePairAlternatives,
            leftData: TraceData,
            rightData: TraceData,
        ): TracePairAlternatives

        data object Prefix : TraceTransformation<TraceTemplate> {
            override fun applyTo(
                traces: TraceAlternatives,
                data: TraceTemplate,
            ): TraceAlternatives = if (data.steps.isEmpty()) traces else TraceAlternatives.Prefix(data, traces)

            override fun applyTo(
                traces: TracePairAlternatives,
                leftData: TraceTemplate,
                rightData: TraceTemplate,
            ): TracePairAlternatives =
                if (leftData.steps.isEmpty() && rightData.steps.isEmpty()) {
                    traces
                } else {
                    TracePairAlternatives.Prefix(leftData, rightData, traces)
                }
        }

        data class Iteration(
            val slot: IterationSlot,
            val iteration: LoopIteration,
        ) : TraceTransformation<Unit> {
            override fun applyTo(
                traces: TraceAlternatives,
                data: Unit,
            ): TraceAlternatives = TraceAlternatives.Iteration(slot, iteration, traces)

            override fun applyTo(
                traces: TracePairAlternatives,
                leftData: Unit,
                rightData: Unit,
            ): TracePairAlternatives = TracePairAlternatives.Iteration(slot, iteration, traces)
        }
    }
}
