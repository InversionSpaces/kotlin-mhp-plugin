package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.mhp.runners.AbstractMhpDiagnosticTest
import org.junit.jupiter.api.Test

class MhpDiagnosticTest : AbstractMhpDiagnosticTest() {
    @Test
    fun testAssignmentRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/assignmentRace.kt")
    }

    @Test
    fun testMultipleLaunches() {
        runTest("src/test/resources/testData/mhpDiagnostic/multipleLaunches.kt")
    }

    @Test
    fun testMultipleAsync() {
        runTest("src/test/resources/testData/mhpDiagnostic/multipleAsync.kt")
    }

    @Test
    fun testHelperLaunch() {
        runTest("src/test/resources/testData/mhpDiagnostic/helperLaunch.kt")
    }

    @Test
    fun testHelperLaunchCrossFile() {
        runTest("src/test/resources/testData/mhpDiagnostic/helperLaunchCrossFile.kt")
    }

    @Test
    fun testHelperLaunchCrossModule() {
        runTest("src/test/resources/testData/mhpDiagnostic/helperLaunchCrossModule.kt")
    }

    @Test
    fun testNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/noRace.kt")
    }

    @Test
    fun testReadReadNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/readReadNoRace.kt")
    }

    @Test
    fun testReadWriteRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/readWriteRace.kt")
    }

    @Test
    fun testBranchConditionRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/branchConditionRace.kt")
    }

    @Test
    fun testLoopConditionRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/loopConditionRace.kt")
    }

    @Test
    fun testContextRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/contextRace.kt")
    }

    @Test
    fun testWithContextJoinsChildren() {
        runTest("src/test/resources/testData/mhpDiagnostic/withContextJoinsChildren.kt")
    }

    @Test
    fun testLambdaLocalRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/lambdaLocalRace.kt")
    }

    @Test
    fun testNestedLambdaLocalRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/nestedLambdaLocalRace.kt")
    }

    @Test
    fun testLoopLocalNonRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/loopLocalNonRace.kt")
    }

    // class property tests

    @Test
    fun testClassPropertyRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyRace.kt")
    }

    @Test
    fun testClassPropertyRaceInside() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyRaceInside.kt")
    }

    @Test
    fun testClassPropertyRaceMixed() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyRaceMixed.kt")
    }

    @Test
    fun testClassPropertyRaceNestedProperty() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyRaceNestedProperty.kt")
    }

    @Test
    fun testClassPropertyRaceTwoMethods() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyRaceTwoMethods.kt")
    }

    @Test
    fun testClassPropertyRaceCrossClass() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyRaceCrossClass.kt")
    }

    @Test
    fun testClassPropertyNoRaceDifferentObjects() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyNoRaceDifferentObjects.kt")
    }

    @Test
    fun testClassPropertyNoRaceDifferentProperties() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyNoRaceDifferentProperties.kt")
    }

    @Test
    fun testClassPropertyNoRaceScoped() {
        runTest("src/test/resources/testData/mhpDiagnostic/classPropertyNoRaceScoped.kt")
    }

    @Test
    fun testLambdaInvokeRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/lambdaInvokeRace.kt")
    }

    @Test
    fun testLambdaArgumentDoesNotDuplicateRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/lambdaArgumentDoesNotDuplicateRace.kt")
    }

    @Test
    fun testClosureIntroducedParameterRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/closureIntroducedParameterRace.kt")
    }

    @Test
    fun testSafeCallLambdaDoesNotDuplicateInvocation() {
        runTest("src/test/resources/testData/mhpDiagnostic/safeCallLambdaDoesNotDuplicateInvocation.kt")
    }

    @Test
    fun testInvokeSharedArgumentRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/invokeSharedArgumentRace.kt")
    }

    @Test
    fun testInvokeOwnLocalNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/invokeOwnLocalNoRace.kt")
    }

    @Test
    fun testLambdaPropertyRaceIsNotCleared() {
        runTest("src/test/resources/testData/mhpDiagnostic/lambdaPropertyRaceIsNotCleared.kt")
    }

    @Test
    fun testCapturedArgumentRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/capturedArgumentRace.kt")
    }

    @Test
    fun testClassLambdaPropertyRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/classLambdaPropertyRace.kt")
    }

    @Test
    fun testSynthesizedAccessRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/synthesizedAccessRace.kt")
    }

    @Test
    fun testThreadSafeNullableTypeAliasNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadSafeNullableTypeAliasNoRace.kt")
    }

    @Test
    fun testThreadSafeUnknownReceiverNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadSafeUnknownReceiverNoRace.kt")
    }

    @Test
    fun testThreadSafeMixedArgumentRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadSafeMixedArgumentRace.kt")
    }

    @Test
    fun testThreadSafeWriteRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadSafeWriteRace.kt")
    }

    @Test
    fun testThreadConfinedClassDispatcherNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedClassDispatcherNoRace.kt")
    }

    @Test
    fun testThreadConfinedLimitedDispatcherNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLimitedDispatcherNoRace.kt")
    }

    @Test
    fun testNestedUnconfinedDispatchersRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/nestedUnconfinedDispatchersRace.kt")
    }

    @Test
    fun testWithContextInheritsLaunchContextNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/withContextInheritsLaunchContextNoRace.kt")
    }

    @Test
    fun testThreadConfinedDifferentInstanceDispatchersRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedDifferentInstanceDispatchersRace.kt")
    }

    @Test
    fun testThreadConfinedDifferentInstanceMainDispatcherNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedDifferentInstanceMainDispatcherNoRace.kt")
    }

    @Test
    fun testPassedCoroutineScopeRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/passedCoroutineScopeRace.kt")
    }

    @Test
    fun testThreadConfinedDifferentDispatcherRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedDifferentDispatcherRace.kt")
    }

    @Test
    fun testThreadConfinedMainImmediateNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedMainImmediateNoRace.kt")
    }

    @Test
    fun testThreadConfinedSeparateLimitedDispatchersRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedSeparateLimitedDispatchersRace.kt")
    }

    @Test
    fun testThreadConfinedLoopLocalDispatcherRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopLocalDispatcherRace.kt")
    }

    @Test
    fun testThreadConfinedLoopDirectDispatcherRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopDirectDispatcherRace.kt")
    }

    @Test
    fun testThreadConfinedLoopOuterLocalNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopOuterLocalNoRace.kt")
    }

    @Test
    fun testThreadConfinedLoopTopLevelDispatcherNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopTopLevelDispatcherNoRace.kt")
    }

    @Test
    fun testThreadConfinedLoopClassDispatcherNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopClassDispatcherNoRace.kt")
    }

    @Test
    fun testThreadConfinedLoopLocalMainAliasNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopLocalMainAliasNoRace.kt")
    }

    @Test
    fun testThreadConfinedLocalDispatcherNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLocalDispatcherNoRace.kt")
    }

    @Test
    fun testThreadConfinedLoopLocalStableAliasNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopLocalStableAliasNoRace.kt")
    }

    @Test
    fun testThreadConfinedMutableDispatcherRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedMutableDispatcherRace.kt")
    }

    @Test
    fun testThreadConfinedParallelismTwoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedParallelismTwoRace.kt")
    }

    @Test
    fun testEventHandlerPattern() {
        runTest("src/test/resources/testData/mhpDiagnostic/eventHandlerPattern.kt")
    }

    @Test
    fun testNestedLoopLaunchRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/nestedLoopLaunchRace.kt")
    }

    @Test
    fun testLoopedHelperLaunchRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/loopedHelperLaunchRace.kt")
    }

    @Test
    fun testLoopedHelperLaunchWithTwoAccesses() {
        runTest("src/test/resources/testData/mhpDiagnostic/loopedHelperLaunchWithTwoAccesses.kt")
    }

    @Test
    fun testForwardedLambdaCaptureAndArgument() {
        runTest("src/test/resources/testData/mhpDiagnostic/forwardedLambdaCaptureAndArgument.kt")
    }

    @Test
    fun testTwoParameterLambdaAliasedArgumentsRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/twoParameterLambdaAliasedArgumentsRace.kt")
    }

    @Test
    fun testNestedHelperScopeIdentity() {
        runTest("src/test/resources/testData/mhpDiagnostic/nestedHelperScopeIdentity.kt")
    }

    @Test
    fun testHardcodedLaunchWithUnknownLambdas() {
        runTest("src/test/resources/testData/mhpDiagnostic/hardcodedLaunchWithUnknownLambdas.kt")
    }

    @Test
    fun testNestedUserScopeFunction() {
        runTest("src/test/resources/testData/mhpDiagnostic/nestedUserScopeFunction.kt")
    }

    @Test
    fun testDirectRecursionApproximated() {
        runTest("src/test/resources/testData/mhpDiagnostic/directRecursionApproximated.kt")
    }

    @Test
    fun testMutualRecursionApproximated() {
        runTest("src/test/resources/testData/mhpDiagnostic/mutualRecursionApproximated.kt")
    }

    @Test
    fun testRecursiveOpaqueArgumentDoesNotReuseOuterClosure() {
        runTest("src/test/resources/testData/mhpDiagnostic/recursiveOpaqueArgumentDoesNotReuseOuterClosure.kt")
    }

    @Test
    fun testThreadConfinedLoopInvokeDispatcherRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/threadConfinedLoopInvokeDispatcherRace.kt")
    }

    @Test
    fun testGenericForwardedLambda() {
        runTest("src/test/resources/testData/mhpDiagnostic/genericForwardedLambda.kt")
    }

    @Test
    fun testDeepCallChainRaceInCallee() {
        runTest("src/test/resources/testData/mhpDiagnostic/deepCallChainRaceInCallee.kt")
    }

    @Test
    fun testExtensionPropertyGetterRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/extensionPropertyGetterRace.kt")
    }

    @Test
    fun testCalleeLoopRaceNotRepeatedAtCallSite() {
        runTest("src/test/resources/testData/mhpDiagnostic/calleeLoopRaceNotRepeatedAtCallSite.kt")
    }
}
