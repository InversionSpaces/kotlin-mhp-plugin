package org.jetbrains.kotlin.mhp.report

import org.jetbrains.kotlin.mhp.models.AccessType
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
        assertEquals(emptyList(), report.functions)
        assertEquals(emptyList(), report.warnings)
    }

    @Test
    fun testAddFunctionAnalyzed() {
        val collector = MhpFindingsCollector()
        collector.addFunction(
            FunctionInfo(
                fqName = "com.example.test",
                status = "analyzed",
                accessTree = "seq\n|-> access (x)",
            ),
        )
        val report = collector.buildReport()

        assertEquals(1, report.summary.functionsAnalyzed)
        assertEquals(0, report.summary.functionsSkipped)
        assertEquals(0, report.summary.functionsFailed)

        val func = report.functions.single()
        assertEquals("com.example.test", func.fqName)
        assertEquals("analyzed", func.status)
        assertEquals("seq\n|-> access (x)", func.accessTree)
        assertEquals(null, func.skipReason)
        assertEquals(null, func.errorKey)
    }

    @Test
    fun testAddFunctionSkipped() {
        val collector = MhpFindingsCollector()
        collector.addFunction(
            FunctionInfo(
                fqName = "com.example.noBody",
                status = "skipped",
                skipReason = "no body",
            ),
        )
        val report = collector.buildReport()

        assertEquals(0, report.summary.functionsAnalyzed)
        assertEquals(1, report.summary.functionsSkipped)

        val func = report.functions.single()
        assertEquals("skipped", func.status)
        assertEquals("no body", func.skipReason)
        assertEquals(null, func.accessTree)
    }

    @Test
    fun testAddFunctionFailed() {
        val collector = MhpFindingsCollector()
        collector.addFunction(
            FunctionInfo(
                fqName = "com.example.broken",
                status = "failed",
                errorKey = "NO_RESOLVED_CALLEE",
                errorDetail = "com.example.broken.foo",
            ),
        )
        val report = collector.buildReport()

        assertEquals(0, report.summary.functionsAnalyzed)
        assertEquals(0, report.summary.functionsSkipped)
        assertEquals(1, report.summary.functionsFailed)

        val func = report.functions.single()
        assertEquals("failed", func.status)
        assertEquals("NO_RESOLVED_CALLEE", func.errorKey)
        assertEquals("com.example.broken.foo", func.errorDetail)
        assertEquals(null, func.accessTree)
    }

    @Test
    fun testAddFunctionWithFindings() {
        val collector = MhpFindingsCollector()
        val finding = createTestFinding("counter")
        collector.addFunction(
            FunctionInfo(
                fqName = "com.example.test",
                status = "analyzed",
                findings = listOf(finding),
                accessTree = "seq",
            ),
        )
        val report = collector.buildReport()

        assertEquals(1, report.summary.totalFindings)
        val func = report.functions.single()
        assertEquals(1, func.findings.size)
        assertEquals("POSSIBLE_DATA_RACE", func.findings[0].ruleId)
        assertEquals("counter", func.findings[0].variable.accessPath)
    }

    @Test
    fun testMixedFunctionStatuses() {
        val collector = MhpFindingsCollector()
        collector.addFunction(FunctionInfo(fqName = "com.example.a", status = "analyzed", accessTree = "seq"))
        collector.addFunction(FunctionInfo(fqName = "com.example.b", status = "analyzed", accessTree = "branch"))
        collector.addFunction(FunctionInfo(fqName = "com.example.c", status = "skipped", skipReason = "no body"))
        collector.addFunction(
            FunctionInfo(
                fqName = "com.example.d",
                status = "failed",
                errorKey = "RECURSIVE_FUNCTION",
                errorDetail = "com.example.d",
            ),
        )
        val report = collector.buildReport()

        assertEquals(2, report.summary.functionsAnalyzed)
        assertEquals(1, report.summary.functionsSkipped)
        assertEquals(1, report.summary.functionsFailed)
        assertEquals(4, report.functions.size)
    }

    @Test
    fun testDuplicateFunctionNamesKept() {
        val collector = MhpFindingsCollector()
        collector.addFunction(FunctionInfo(fqName = "com.example.test", status = "analyzed", accessTree = "seq"))
        collector.addFunction(FunctionInfo(fqName = "com.example.test", status = "analyzed", accessTree = "branch"))
        val report = collector.buildReport()

        assertEquals(2, report.summary.functionsAnalyzed)
        assertEquals(2, report.functions.size)
        assertEquals("seq", report.functions[0].accessTree)
        assertEquals("branch", report.functions[1].accessTree)
    }

    @Test
    fun testMultipleFindings() {
        val collector = MhpFindingsCollector()
        collector.addFunction(
            FunctionInfo(
                fqName = "com.example.test",
                status = "analyzed",
                findings = listOf(createTestFinding("x"), createTestFinding("y")),
                accessTree = "seq",
            ),
        )
        collector.addFunction(
            FunctionInfo(
                fqName = "com.example.other",
                status = "analyzed",
                findings = listOf(createTestFinding("z")),
                accessTree = "seq",
            ),
        )
        val report = collector.buildReport()

        assertEquals(3, report.summary.totalFindings)
        assertEquals(2, report.functions[0].findings.size)
        assertEquals(1, report.functions[1].findings.size)
    }

    @Test
    fun testAddWarning() {
        val collector = MhpFindingsCollector()
        collector.addWarning("UNHANDLED_ARGUMENT_VALUE", "expression: foo()")
        collector.addWarning("UNHANDLED_ARGUMENT_VALUE", "property access: bar")
        val report = collector.buildReport()

        assertEquals(2, report.summary.totalWarnings)
        assertEquals(2, report.warnings.size)
        assertEquals("UNHANDLED_ARGUMENT_VALUE", report.warnings[0].key)
        assertEquals("expression: foo()", report.warnings[0].detail)
    }

    private fun createTestFinding(variableName: String): MhpFinding =
        MhpFinding(
            ruleId = "POSSIBLE_DATA_RACE",
            severity = "warning",
            variable =
                VariableInfo(
                    accessPath = variableName,
                    fqNames = listOf("com.example.$variableName"),
                ),
            first =
                AccessInfo(
                    message = "<current context>",
                    location =
                        LocationInfo(
                            file = "Test.kt",
                            startLine = 10,
                            startColumn = 5,
                            endLine = 10,
                            endColumn = 12,
                        ),
                    trace = listOf(TraceEntry(message = "access:shared")),
                    scope = "defined (Test.kt:5:1)",
                    context = "<current context>",
                    type = AccessType.UNKNOWN,
                ),
            second =
                AccessInfo(
                    message = "<current context>",
                    location =
                        LocationInfo(
                            file = "Test.kt",
                            startLine = 14,
                            startColumn = 5,
                            endLine = 14,
                            endColumn = 12,
                        ),
                    trace = listOf(TraceEntry(message = "access:shared")),
                    scope = "defined (Test.kt:5:1)",
                    context = "<current context>",
                    type = AccessType.UNKNOWN,
                ),
        )
}
