package org.example.mhp

import org.example.mhp.runners.AbstractAccessTreeTest
import org.junit.jupiter.api.Test

class AccessTreeTest : AbstractAccessTreeTest() {

    @Test
    fun testSimple() {
        runTest("src/test/resources/testData/accessTree/simple.kt")
    }

    @Test
    fun testAccess() {
        runTest("src/test/resources/testData/accessTree/access.kt")
    }

    @Test
    fun testSeq() {
        runTest("src/test/resources/testData/accessTree/seq.kt")
    }

    @Test
    fun testBranchIf() {
        runTest("src/test/resources/testData/accessTree/branchIf.kt")
    }

    @Test
    fun testBranchWhen() {
        runTest("src/test/resources/testData/accessTree/branchWhen.kt")
    }

    @Test
    fun testRepeatFor() {
        runTest("src/test/resources/testData/accessTree/repeatFor.kt")
    }

    @Test
    fun testRepeatWhile() {
        runTest("src/test/resources/testData/accessTree/repeatWhile.kt")
    }

    @Test
    fun testScope() {
        runTest("src/test/resources/testData/accessTree/scope.kt")
    }

    @Test
    fun testLaunch() {
        runTest("src/test/resources/testData/accessTree/launch.kt")
    }

    @Test
    fun testContext() {
        runTest("src/test/resources/testData/accessTree/context.kt")
    }

    @Test
    fun testCallHelper() {
        runTest("src/test/resources/testData/accessTree/callHelper.kt")
    }

    @Test
    fun testSeqHelperCalls() {
        runTest("src/test/resources/testData/accessTree/seqHelperCalls.kt")
    }

    @Test
    fun testNestedScopes() {
        runTest("src/test/resources/testData/accessTree/nestedScopes.kt")
    }

    @Test
    fun testMultipleLaunches() {
        runTest("src/test/resources/testData/accessTree/multipleLaunches.kt")
    }

    @Test
    fun testLaunchWithHelper() {
        runTest("src/test/resources/testData/accessTree/launchWithHelper.kt")
    }

    @Test
    fun testBranchWithLaunches() {
        runTest("src/test/resources/testData/accessTree/branchWithLaunches.kt")
    }

    @Test
    fun testReceiverLaunch() {
        runTest("src/test/resources/testData/accessTree/receiverLaunch.kt")
    }

    @Test
    fun testReceiverScopeLaunch() {
        runTest("src/test/resources/testData/accessTree/receiverScopeLaunch.kt")
    }

    @Test
    fun testCallReceiverHelper() {
        runTest("src/test/resources/testData/accessTree/callReceiverHelper.kt")
    }

    @Test
    fun testCallReceiverHelperMultipleLaunches() {
        runTest("src/test/resources/testData/accessTree/callReceiverHelperMultipleLaunches.kt")
    }

    @Test
    fun testCallReceiverHelperNestedScopes() {
        runTest("src/test/resources/testData/accessTree/callReceiverHelperNestedScopes.kt")
    }

    @Test
    fun testCallWithLocalVar() {
        runTest("src/test/resources/testData/accessTree/callWithLocalVar.kt")
    }

    @Test
    fun testLocalVarInTest() {
        runTest("src/test/resources/testData/accessTree/localVarInTest.kt")
    }

    @Test
    fun testHelperWithLocalVarAndParam() {
        runTest("src/test/resources/testData/accessTree/helperWithLocalVarAndParam.kt")
    }

    @Test
    fun testLambdaWithLocalVar() {
        runTest("src/test/resources/testData/accessTree/lambdaWithLocalVar.kt")
    }

    @Test
    fun testHelperWithLambdaAndLocalVar() {
        runTest("src/test/resources/testData/accessTree/helperWithLambdaAndLocalVar.kt")
    }

    @Test
    fun testLocalVarPassedToLambda() {
        runTest("src/test/resources/testData/accessTree/localVarPassedToLambda.kt")
    }

    @Test
    fun testHelperWithTwoParamLambda() {
        runTest("src/test/resources/testData/accessTree/helperWithTwoParamLambda.kt")
    }

    @Test
    fun testLoopWithLocalAndLaunches() {
        runTest("src/test/resources/testData/accessTree/loopWithLocalAndLaunches.kt")
    }

    @Test
    fun testNestedLoopLambdaLocal() {
        runTest("src/test/resources/testData/accessTree/nestedLoopLambdaLocal.kt")
    }

    @Test
    fun testLambdaMultipleLocals() {
        runTest("src/test/resources/testData/accessTree/lambdaMultipleLocals.kt")
    }

    @Test
    fun testLoopLocalWithHelper() {
        runTest("src/test/resources/testData/accessTree/loopLocalWithHelper.kt")
    }

    @Test
    fun testBranchWithLocals() {
        runTest("src/test/resources/testData/accessTree/branchWithLocals.kt")
    }
}
