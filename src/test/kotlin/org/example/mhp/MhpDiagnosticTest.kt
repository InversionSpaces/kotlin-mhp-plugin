package org.example.mhp

import org.example.mhp.runners.AbstractMhpDiagnosticTest
import org.junit.jupiter.api.Test

class MhpDiagnosticTest : AbstractMhpDiagnosticTest() {

    @Test
    fun testMultipleLaunches() {
        runTest("src/test/resources/testData/mhpDiagnostic/multipleLaunches.kt")
    }

    @Test
    fun testHelperLaunch() {
        runTest("src/test/resources/testData/mhpDiagnostic/helperLaunch.kt")
    }

    @Test
    fun testNoRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/noRace.kt")
    }

    @Test
    fun testContextRace() {
        runTest("src/test/resources/testData/mhpDiagnostic/contextRace.kt")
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
}
