package org.jetbrains.kotlin.mhp.checker

import org.jetbrains.kotlin.mhp.analysis.AccessTrace
import org.jetbrains.kotlin.mhp.analysis.BindingStep
import org.jetbrains.kotlin.mhp.analysis.Trace
import org.jetbrains.kotlin.mhp.analysis.TraceStep
import org.jetbrains.kotlin.mhp.analysis.TraceStep.Execution
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.LoopIteration

internal class TracePairReportability(
    private val left: AccessTrace,
    private val right: AccessTrace,
) {
    private val sharedStepPairs = left.trace.steps
        .zip(right.trace.steps)
        .takeWhile { (left, right) -> left.execution == right.execution }
    private val leftTail = left.trace.steps.drop(sharedStepPairs.size)
    private val rightTail = right.trace.steps.drop(sharedStepPairs.size)
    private val callerBoundary = sharedStepPairs
        .asSequence()
        .mapNotNull { (leftStep, rightStep) -> sharedCall(leftStep, rightStep) }
        .firstOrNull { !it.bothAccessesGoThroughCallerLambda }

    // TODO: Understand this predicate, maybe refactor
    fun shouldReport(): Boolean = atLeastOneAccessGoesThroughCallerLambda() || tracesDifferInCallerCode()

    private fun atLeastOneAccessGoesThroughCallerLambda(): Boolean =
        callerBoundary?.let { it.leftGoesThroughCallerLambda || it.rightGoesThroughCallerLambda } ?: false

    private fun tracesDifferInCallerCode(): Boolean {
        callerBoundary?.let { return it.hasDifferentFunctionArgumentBindings }
        if (!startWithDifferentIterationsOfSameLoop()) return true
        if (!shareCallAfterLoopIteration()) return true
        return haveSameTailAfterLoopIteration()
    }

    private fun sharedCall(
        leftStep: TraceStep<LoopIteration>,
        rightStep: TraceStep<LoopIteration>,
    ): SharedCall? {
        val execution = leftStep.execution as? Execution.FunctionCall ?: return null
        require(rightStep.execution == execution) { "Shared call must be at the same execution" }
        return SharedCall(
            leftStep = leftStep,
            rightStep = rightStep,
            leftGoesThroughCallerLambda = left.executesClosurePassedAt(execution),
            rightGoesThroughCallerLambda = right.executesClosurePassedAt(execution),
        )
    }

    private fun startWithDifferentIterationsOfSameLoop(): Boolean = sharedDivergingLoop() != null

    private fun sharedDivergingLoop(): Location? {
        val leftLoop = leftTail.firstOrNull()?.execution as? Execution.LoopIteration
        val rightLoop = rightTail.firstOrNull()?.execution as? Execution.LoopIteration
        return leftLoop?.loop?.takeIf { loop ->
            loop == rightLoop?.loop && leftLoop.iteration != rightLoop.iteration
        }
    }

    private fun shareCallAfterLoopIteration(): Boolean =
        leftTail
            .drop(1)
            .zip(rightTail.drop(1))
            .takeWhile { (left, right) -> left.execution == right.execution }
            .any { (left, _) -> left.execution is Execution.FunctionCall }

    private fun haveSameTailAfterLoopIteration(): Boolean {
        val loop = sharedDivergingLoop() ?: return false
        return leftTail.drop(1).sameExceptIterationOf(rightTail.drop(1), loop)
    }

    private fun List<TraceStep<LoopIteration>>.sameExceptIterationOf(
        other: List<TraceStep<LoopIteration>>,
        loop: Location,
    ): Boolean = size == other.size && zip(other).all { (left, right) -> left.sameExceptIterationOf(right, loop) }

    private fun TraceStep<LoopIteration>.sameExceptIterationOf(
        other: TraceStep<LoopIteration>,
        loop: Location,
    ): Boolean = binding == other.binding && execution.sameExceptIterationOf(other.execution, loop)

    private fun Execution<LoopIteration>.sameExceptIterationOf(
        other: Execution<LoopIteration>,
        loop: Location,
    ): Boolean =
        when (this) {
            is Execution.FunctionCall -> this == other
            is Execution.LoopIteration ->
                other is Execution.LoopIteration &&
                    this.loop == other.loop &&
                    (this.loop == loop || iteration == other.iteration)

            is Execution.LambdaExpansion ->
                other is Execution.LambdaExpansion &&
                    location == other.location &&
                    closureTrace.steps.sameExceptIterationOf(other.closureTrace.steps, loop)

            is Execution.ConservativelyExecutedClosure ->
                other is Execution.ConservativelyExecutedClosure &&
                    location == other.location &&
                    closureTrace.steps.sameExceptIterationOf(other.closureTrace.steps, loop)
        }

    private fun AccessTrace.executesClosurePassedAt(call: Execution.FunctionCall): Boolean =
        trace.steps.withIndex().any { (index, step) ->
            when (val execution = step.execution) {
                is Execution.LambdaExpansion -> execution.closureTrace.containsFunctionArgumentBindingAt(call)
                is Execution.ConservativelyExecutedClosure ->
                    containsCallBefore(call, index) ||
                        execution.closureTrace.containsFunctionArgumentBindingAt(call)

                is Execution.FunctionCall,
                is Execution.LoopIteration,
                -> false
            }
        }

    private fun AccessTrace.containsCallBefore(
        call: Execution.FunctionCall,
        endIndex: Int,
    ): Boolean = trace.steps.take(endIndex).any { it.execution == call }

    private fun Trace.containsFunctionArgumentBindingAt(call: Execution.FunctionCall): Boolean =
        steps.any { step ->
            step.execution == call && step.binding is BindingStep.FunctionArgument
        }

    private data class SharedCall(
        val leftStep: TraceStep<LoopIteration>,
        val rightStep: TraceStep<LoopIteration>,
        val leftGoesThroughCallerLambda: Boolean,
        val rightGoesThroughCallerLambda: Boolean,
    ) {
        val bothAccessesGoThroughCallerLambda: Boolean
            get() = leftGoesThroughCallerLambda && rightGoesThroughCallerLambda

        val hasDifferentFunctionArgumentBindings: Boolean get() {
            val leftParameter = (leftStep.binding as? BindingStep.FunctionArgument)?.parameter
            val rightParameter = (rightStep.binding as? BindingStep.FunctionArgument)?.parameter
            return leftParameter != rightParameter
        }
    }
}
