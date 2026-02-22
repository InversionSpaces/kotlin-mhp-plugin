package org.jetbrains.kotlin.mhp.report

import kotlin.test.Test
import kotlin.test.assertEquals

class MhpFindingsCollectorTest {
    @Test
    fun testEmptyReport() {
        val collector = MhpFindingsCollector()
        val report = collector.buildReport()

        assertEquals("1.0", report.version)
        assertEquals("kotlin-mhp-plugin", report.tool.name)
        assertEquals(0, report.summary.totalFindings)
        assertEquals(0, report.summary.totalWarnings)
        assertEquals(0, report.summary.functionsAnalyzed)
        assertEquals(0, report.summary.functionsSkipped)
        assertEquals(0, report.summary.functionsFailed)
        assertEquals(emptyMap(), report.functions)
        assertEquals(emptyList(), report.findings)
        assertEquals(emptyList(), report.warnings)
    }

    @Test
    fun testAddFunctionAnalyzed() {
        val collector = MhpFindingsCollector()
        collector.addFunctionAnalyzed("com.example.test", "test", "seq\n|-> access (x)")
        val report = collector.buildReport()

        assertEquals(1, report.summary.functionsAnalyzed)
        assertEquals(0, report.summary.functionsSkipped)
        assertEquals(0, report.summary.functionsFailed)

        val func = report.functions["com.example.test"]
        requireNotNull(func)
        assertEquals("test", func.name)
        assertEquals("com.example.test", func.fqName)
        assertEquals("analyzed", func.status)
        assertEquals("seq\n|-> access (x)", func.accessTree)
        assertEquals(null, func.skipReason)
        assertEquals(null, func.errorKey)
    }

    @Test
    fun testAddFunctionSkipped() {
        val collector = MhpFindingsCollector()
        collector.addFunctionSkipped("com.example.noBody", "noBody", "no body")
        val report = collector.buildReport()

        assertEquals(0, report.summary.functionsAnalyzed)
        assertEquals(1, report.summary.functionsSkipped)

        val func = report.functions["com.example.noBody"]
        requireNotNull(func)
        assertEquals("skipped", func.status)
        assertEquals("no body", func.skipReason)
        assertEquals(null, func.accessTree)
    }

    @Test
    fun testAddFunctionFailed() {
        val collector = MhpFindingsCollector()
        collector.addFunctionFailed("com.example.broken", "broken", "NO_RESOLVED_CALLEE", "com.example.broken.foo")
        val report = collector.buildReport()

        assertEquals(0, report.summary.functionsAnalyzed)
        assertEquals(0, report.summary.functionsSkipped)
        assertEquals(1, report.summary.functionsFailed)

        val func = report.functions["com.example.broken"]
        requireNotNull(func)
        assertEquals("failed", func.status)
        assertEquals("NO_RESOLVED_CALLEE", func.errorKey)
        assertEquals("com.example.broken.foo", func.errorDetail)
        assertEquals(null, func.accessTree)
    }

    @Test
    fun testAddFinding() {
        val collector = MhpFindingsCollector()
        val finding = createTestFinding("counter", "com.example.test")
        collector.addFinding(finding)
        collector.addFunctionAnalyzed("com.example.test", "test", "seq")
        val report = collector.buildReport()

        assertEquals(1, report.summary.totalFindings)
        assertEquals(1, report.findings.size)
        assertEquals("POSSIBLE_DATA_RACE", report.findings[0].ruleId)
        assertEquals("counter", report.findings[0].variable.name)
        assertEquals("com.example.test", report.findings[0].functionFqName)
    }

    @Test
    fun testMixedFunctionStatuses() {
        val collector = MhpFindingsCollector()
        collector.addFunctionAnalyzed("com.example.a", "a", "seq")
        collector.addFunctionAnalyzed("com.example.b", "b", "branch")
        collector.addFunctionSkipped("com.example.c", "c", "no body")
        collector.addFunctionFailed("com.example.d", "d", "RECURSIVE_FUNCTION", "com.example.d")
        val report = collector.buildReport()

        assertEquals(2, report.summary.functionsAnalyzed)
        assertEquals(1, report.summary.functionsSkipped)
        assertEquals(1, report.summary.functionsFailed)
        assertEquals(4, report.functions.size)
    }

    @Test
    fun testDuplicateFunctionIgnored() {
        val collector = MhpFindingsCollector()
        collector.addFunctionAnalyzed("com.example.test", "test", "seq")
        collector.addFunctionAnalyzed("com.example.test", "test", "branch")
        val report = collector.buildReport()

        assertEquals(2, report.summary.functionsAnalyzed)
        assertEquals(1, report.functions.size)
        assertEquals("seq", report.functions["com.example.test"]?.accessTree)
    }

    @Test
    fun testMultipleFindings() {
        val collector = MhpFindingsCollector()
        collector.addFinding(createTestFinding("x", "com.example.test"))
        collector.addFinding(createTestFinding("y", "com.example.test"))
        collector.addFinding(createTestFinding("z", "com.example.other"))
        val report = collector.buildReport()

        assertEquals(3, report.summary.totalFindings)
        assertEquals(3, report.findings.size)
    }

    @Test
    fun testAddWarning() {
        val collector = MhpFindingsCollector()
        collector.addWarning("com.example.test", "UNHANDLED_ARGUMENT_VALUE", "expression: foo()")
        collector.addWarning("com.example.test", "UNHANDLED_ARGUMENT_VALUE", "property access: bar")
        val report = collector.buildReport()

        assertEquals(2, report.summary.totalWarnings)
        assertEquals(2, report.warnings.size)
        assertEquals("UNHANDLED_ARGUMENT_VALUE", report.warnings[0].key)
        assertEquals("expression: foo()", report.warnings[0].detail)
        assertEquals("com.example.test", report.warnings[0].functionFqName)
    }

    private fun createTestFinding(variableName: String, functionFqName: String): MhpFinding =
        MhpFinding(
            ruleId = "POSSIBLE_DATA_RACE",
            severity = "warning",
            variable = VariableInfo(
                name = variableName,
                fqName = "$functionFqName.$variableName",
                rendered = "$functionFqName.$variableName",
            ),
            functionFqName = functionFqName,
            first = AccessInfo(
                message = "Possible data race on '$variableName': accessed in the current coroutine context",
                location = LocationInfo(file = "Test.kt", startLine = 10, startColumn = 5),
                trace = listOf(TraceEntry("Test.kt:10:5")),
                scope = ScopeInfo(kind = "defined", rendered = "defined (Test.kt:5:1)"),
                context = ContextInfo(kind = "current", rendered = "accessed in the current coroutine context"),
            ),
            second = AccessInfo(
                message = "Possible data race on '$variableName': accessed in the current coroutine context",
                location = LocationInfo(file = "Test.kt", startLine = 14, startColumn = 5),
                trace = listOf(TraceEntry("Test.kt:14:5")),
                scope = ScopeInfo(kind = "defined", rendered = "defined (Test.kt:5:1)"),
                context = ContextInfo(kind = "current", rendered = "accessed in the current coroutine context"),
            ),
        )
}
