package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.mhp.runners.AbstractAccessTreeTest
import org.junit.jupiter.api.Test

class AccessTreeTest : AbstractAccessTreeTest() {
    // basic

    @Test
    fun testSimple() {
        runTest("src/test/resources/testData/accessTree/basic/simple.kt")
    }

    @Test
    fun testAccess() {
        runTest("src/test/resources/testData/accessTree/basic/access.kt")
    }

    @Test
    fun testSeq() {
        runTest("src/test/resources/testData/accessTree/basic/seq.kt")
    }

    // branch

    @Test
    fun testBranchIf() {
        runTest("src/test/resources/testData/accessTree/branch/branchIf.kt")
    }

    @Test
    fun testBranchWhen() {
        runTest("src/test/resources/testData/accessTree/branch/branchWhen.kt")
    }

    @Test
    fun testBranchWithLaunches() {
        runTest("src/test/resources/testData/accessTree/branch/branchWithLaunches.kt")
    }

    @Test
    fun testBranchWithLocals() {
        runTest("src/test/resources/testData/accessTree/branch/branchWithLocals.kt")
    }

    @Test
    fun testBranchConditionAccess() {
        runTest("src/test/resources/testData/accessTree/branch/branchConditionAccess.kt")
    }

    @Test
    fun testWhenConditionAccess() {
        runTest("src/test/resources/testData/accessTree/branch/whenConditionAccess.kt")
    }

    @Test
    fun testWhenSubjectAccess() {
        runTest("src/test/resources/testData/accessTree/branch/whenSubjectAccess.kt")
    }

    // loop

    @Test
    fun testRepeatFor() {
        runTest("src/test/resources/testData/accessTree/loop/repeatFor.kt")
    }

    @Test
    fun testRepeatWhile() {
        runTest("src/test/resources/testData/accessTree/loop/repeatWhile.kt")
    }

    @Test
    fun testLoopConditionAccess() {
        runTest("src/test/resources/testData/accessTree/loop/loopConditionAccess.kt")
    }

    @Test
    fun testDoWhileConditionAccess() {
        runTest("src/test/resources/testData/accessTree/loop/doWhileConditionAccess.kt")
    }

    @Test
    fun testLoopWithLocalAndLaunches() {
        runTest("src/test/resources/testData/accessTree/loop/loopWithLocalAndLaunches.kt")
    }

    @Test
    fun testLoopLocalWithHelper() {
        runTest("src/test/resources/testData/accessTree/loop/loopLocalWithHelper.kt")
    }

    @Test
    fun testNestedLoopLambdaLocal() {
        runTest("src/test/resources/testData/accessTree/loop/nestedLoopLambdaLocal.kt")
    }

    // coroutine

    @Test
    fun testScope() {
        runTest("src/test/resources/testData/accessTree/coroutine/scope.kt")
    }

    @Test
    fun testLaunch() {
        runTest("src/test/resources/testData/accessTree/coroutine/launch.kt")
    }

    @Test
    fun testMultipleLaunches() {
        runTest("src/test/resources/testData/accessTree/coroutine/multipleLaunches.kt")
    }

    @Test
    fun testNestedScopes() {
        runTest("src/test/resources/testData/accessTree/coroutine/nestedScopes.kt")
    }

    @Test
    fun testContext() {
        runTest("src/test/resources/testData/accessTree/coroutine/context.kt")
    }

    @Test
    fun testDynamicContextReturnType() {
        runTest("src/test/resources/testData/accessTree/coroutine/dynamicContextReturnType.kt")
    }

    @Test
    fun testLaunchWithHelper() {
        runTest("src/test/resources/testData/accessTree/coroutine/launchWithHelper.kt")
    }

    // call

    @Test
    fun testCallHelper() {
        runTest("src/test/resources/testData/accessTree/call/callHelper.kt")
    }

    @Test
    fun testSeqHelperCalls() {
        runTest("src/test/resources/testData/accessTree/call/seqHelperCalls.kt")
    }

    @Test
    fun testCallWithLocalVar() {
        runTest("src/test/resources/testData/accessTree/call/callWithLocalVar.kt")
    }

    @Test
    fun testCallReceiverHelper() {
        runTest("src/test/resources/testData/accessTree/call/callReceiverHelper.kt")
    }

    @Test
    fun testCallReceiverHelperMultipleLaunches() {
        runTest("src/test/resources/testData/accessTree/call/callReceiverHelperMultipleLaunches.kt")
    }

    @Test
    fun testCallReceiverHelperNestedScopes() {
        runTest("src/test/resources/testData/accessTree/call/callReceiverHelperNestedScopes.kt")
    }

    @Test
    fun testReceiverLaunch() {
        runTest("src/test/resources/testData/accessTree/call/receiverLaunch.kt")
    }

    @Test
    fun testReceiverScopeLaunch() {
        runTest("src/test/resources/testData/accessTree/call/receiverScopeLaunch.kt")
    }

    @Test
    fun testCallVararg() {
        runTest("src/test/resources/testData/accessTree/call/callVararg.kt")
    }

    @Test
    fun testCallVarargSpread() {
        runTest("src/test/resources/testData/accessTree/call/callVarargSpread.kt")
    }

    @Test
    fun testChainedCall() {
        runTest("src/test/resources/testData/accessTree/call/chainedCall.kt")
    }

    @Test
    fun testLocalCallablePass() {
        runTest("src/test/resources/testData/accessTree/call/localCallablePass.kt")
    }

    @Test
    fun testCallablePassThroughLet() {
        runTest("src/test/resources/testData/accessTree/call/callablePassThroughLet.kt")
    }

    @Test
    fun testCallablePassThroughCall() {
        runTest("src/test/resources/testData/accessTree/call/callablePassThroughCall.kt")
    }

    @Test
    fun testCallableRefInvokerBound() {
        runTest("src/test/resources/testData/accessTree/call/callableRefInvokerBound.kt")
    }

    @Test
    fun testCallableRefInvokerTopLevel() {
        runTest("src/test/resources/testData/accessTree/call/callableRefInvokerTopLevel.kt")
    }

    @Test
    fun testCallableRefWithDefaultParams() {
        runTest("src/test/resources/testData/accessTree/call/callableRefWithDefaultParams.kt")
    }

    @Test
    fun testCallableRefPassedToHelper() {
        runTest("src/test/resources/testData/accessTree/call/callableRefPassedToHelper.kt")
    }

    @Test
    fun testCallableRefForEachBound() {
        runTest("src/test/resources/testData/accessTree/call/callableRefForEachBound.kt")
    }

    @Test
    fun testCallableRefForEachTopLevel() {
        runTest("src/test/resources/testData/accessTree/call/callableRefForEachTopLevel.kt")
    }

    @Test
    fun testCallableRefAbstract() {
        runTest("src/test/resources/testData/accessTree/call/callableRefAbstract.kt")
    }

    @Test
    fun testCallableRefUnbound() {
        runTest("src/test/resources/testData/accessTree/call/callableRefUnbound.kt")
    }

    @Test
    fun testCallableRefImplicitThis() {
        runTest("src/test/resources/testData/accessTree/call/callableRefImplicitThis.kt")
    }

    @Test
    fun testCallableRefConstructor() {
        runTest("src/test/resources/testData/accessTree/call/callableRefConstructor.kt")
    }

    @Test
    fun testCallHelperCrossFile() {
        runTest("src/test/resources/testData/accessTree/call/callHelperCrossFile.kt")
    }

    @Test
    fun testCallHelperCrossModule() {
        runTest("src/test/resources/testData/accessTree/call/callHelperCrossModule.kt")
    }

    @Test
    fun testSynthesizedAccessLambda() {
        runTest("src/test/resources/testData/accessTree/call/synthesizedAccessLambda.kt")
    }

    // local

    @Test
    fun testLocalVarInTest() {
        runTest("src/test/resources/testData/accessTree/local/localVarInTest.kt")
    }

    @Test
    fun testLocalVarPassedToLambda() {
        runTest("src/test/resources/testData/accessTree/local/localVarPassedToLambda.kt")
    }

    @Test
    fun testLambdaWithLocalVar() {
        runTest("src/test/resources/testData/accessTree/local/lambdaWithLocalVar.kt")
    }

    @Test
    fun testLambdaMultipleLocals() {
        runTest("src/test/resources/testData/accessTree/local/lambdaMultipleLocals.kt")
    }

    @Test
    fun testHelperWithLambdaAndLocalVar() {
        runTest("src/test/resources/testData/accessTree/local/helperWithLambdaAndLocalVar.kt")
    }

    @Test
    fun testHelperWithLocalVarAndParam() {
        runTest("src/test/resources/testData/accessTree/local/helperWithLocalVarAndParam.kt")
    }

    @Test
    fun testHelperWithTwoParamLambda() {
        runTest("src/test/resources/testData/accessTree/local/helperWithTwoParamLambda.kt")
    }

    // stdlib

    @Test
    fun testScopeFunctionLet() {
        runTest("src/test/resources/testData/accessTree/stdlib/scopeFunctionLet.kt")
    }

    @Test
    fun testScopeFunctionRun() {
        runTest("src/test/resources/testData/accessTree/stdlib/scopeFunctionRun.kt")
    }

    @Test
    fun testScopeFunctionRunTopLevel() {
        runTest("src/test/resources/testData/accessTree/stdlib/scopeFunctionRunTopLevel.kt")
    }

    @Test
    fun testScopeFunctionApply() {
        runTest("src/test/resources/testData/accessTree/stdlib/scopeFunctionApply.kt")
    }

    @Test
    fun testScopeFunctionAlso() {
        runTest("src/test/resources/testData/accessTree/stdlib/scopeFunctionAlso.kt")
    }

    @Test
    fun testScopeFunctionWith() {
        runTest("src/test/resources/testData/accessTree/stdlib/scopeFunctionWith.kt")
    }

    @Test
    fun testCollectionForEach() {
        runTest("src/test/resources/testData/accessTree/stdlib/collectionForEach.kt")
    }

    @Test
    fun testCollectionMap() {
        runTest("src/test/resources/testData/accessTree/stdlib/collectionMap.kt")
    }

    @Test
    fun testCollectionFilter() {
        runTest("src/test/resources/testData/accessTree/stdlib/collectionFilter.kt")
    }

    @Test
    fun testCollectionFlatMap() {
        runTest("src/test/resources/testData/accessTree/stdlib/collectionFlatMap.kt")
    }

    @Test
    fun testStdlibRepeat() {
        runTest("src/test/resources/testData/accessTree/stdlib/stdlibRepeat.kt")
    }

    @Test
    fun testSynchronizedBlock() {
        runTest("src/test/resources/testData/accessTree/stdlib/synchronizedBlock.kt")
    }

    @Test
    fun testBuildListFunction() {
        runTest("src/test/resources/testData/accessTree/stdlib/buildListFunction.kt")
    }

    @Test
    fun testBuildStringFunction() {
        runTest("src/test/resources/testData/accessTree/stdlib/buildStringFunction.kt")
    }

    // classMethod

    @Test
    fun testClassMethodLaunch() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodLaunch.kt")
    }

    @Test
    fun testClassMethodTwoObjects() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodTwoObjects.kt")
    }

    @Test
    fun testClassMethodTwoMethods() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodTwoMethods.kt")
    }

    @Test
    fun testClassMethodLocalObject() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodLocalObject.kt")
    }

    @Test
    fun testClassMethodCallsMethod() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodCallsMethod.kt")
    }

    @Test
    fun testClassMethodNestedProperty() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodNestedProperty.kt")
    }

    @Test
    fun testClassMethodWithParameter() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodWithParameter.kt")
    }

    @Test
    fun testClassMethodDeepCallChain() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodDeepCallChain.kt")
    }

    @Test
    fun testClassMethodNestedClass() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodNestedClass.kt")
    }

    @Test
    fun testClassMethodLambdaProperty() {
        runTest("src/test/resources/testData/accessTree/classMethod/classMethodLambdaProperty.kt")
    }

    // expression

    @Test
    fun testVarInitializer() {
        runTest("src/test/resources/testData/accessTree/expression/varInitializer.kt")
    }

    @Test
    fun testVarAssignment() {
        runTest("src/test/resources/testData/accessTree/expression/varAssignment.kt")
    }

    @Test
    fun testVarAssignmentProperty() {
        runTest("src/test/resources/testData/accessTree/expression/varAssignmentProperty.kt")
    }

    @Test
    fun testComputedExtensionProperty() {
        runTest("src/test/resources/testData/accessTree/expression/computedExtensionProperty.kt")
    }

    @Test
    fun testExtensionPropertyAccessors() {
        runTest("src/test/resources/testData/accessTree/expression/extensionPropertyAccessors.kt")
    }

    @Test
    fun testNonExtensionComputedProperty() {
        runTest("src/test/resources/testData/accessTree/expression/nonExtensionComputedProperty.kt")
    }

    @Test
    fun testAccessTypes() {
        runTest("src/test/resources/testData/accessTree/expression/accessTypes.kt")
    }

    @Test
    fun testConstructorCall() {
        runTest("src/test/resources/testData/accessTree/expression/constructorCall.kt")
    }

    @Test
    fun testCallAsArgument() {
        runTest("src/test/resources/testData/accessTree/expression/callAsArgument.kt")
    }

    @Test
    fun testElvisExpression() {
        runTest("src/test/resources/testData/accessTree/expression/elvisExpression.kt")
    }

    @Test
    fun testTryCatchLaunch() {
        runTest("src/test/resources/testData/accessTree/expression/tryCatchLaunch.kt")
    }
}
