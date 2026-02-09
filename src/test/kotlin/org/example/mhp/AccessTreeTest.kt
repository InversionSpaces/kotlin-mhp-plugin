package org.example.mhp

import org.example.mhp.runners.AbstractAccessTreeTest
import org.junit.jupiter.api.Test

class AccessTreeTest : AbstractAccessTreeTest() {

    @Test
    fun testSimple() {
        runTest("src/test/resources/testData/accessTree/simple.kt")
    }
}
