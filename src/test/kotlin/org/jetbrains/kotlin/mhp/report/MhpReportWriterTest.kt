package org.jetbrains.kotlin.mhp.report

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MhpReportWriterTest {
    @Test
    fun testWriteEmptyReport() {
        val file = File.createTempFile("mhp-report-", ".json")
        file.deleteOnExit()

        val report = MhpReport(
            tool = ToolInfo(version = "1.0-SNAPSHOT"),
            analysisTimestamp = "2026-02-19T12:00:00Z",
            functions = emptyMap(),
            findings = emptyList(),
            warnings = emptyList(),
            summary = MhpSummary(
                totalFindings = 0,
                totalWarnings = 0,
                functionsAnalyzed = 0,
                functionsSkipped = 0,
                functionsFailed = 0,
            ),
        )

        MhpReportWriter.writeReport(file, report)

        val content = file.readText()
        val json = Json.parseToJsonElement(content).jsonObject

        assertEquals("1.0", json["version"]?.jsonPrimitive?.content)
        assertEquals("kotlin-mhp-plugin", json["tool"]?.jsonObject?.get("name")?.jsonPrimitive?.content)
        assertEquals("1.0-SNAPSHOT", json["tool"]?.jsonObject?.get("version")?.jsonPrimitive?.content)
        assertEquals("2026-02-19T12:00:00Z", json["analysisTimestamp"]?.jsonPrimitive?.content)
        assertTrue(json["findings"]?.jsonArray?.isEmpty() ?: false)
        assertEquals(0, json["summary"]?.jsonObject?.get("totalFindings")?.jsonPrimitive?.content?.toInt())
    }

    @Test
    fun testWriteReportWithFindings() {
        val file = File.createTempFile("mhp-report-", ".json")
        file.deleteOnExit()

        val report = MhpReport(
            tool = ToolInfo(version = "1.0-SNAPSHOT"),
            analysisTimestamp = "2026-02-19T12:00:00Z",
            functions = mapOf(
                "com.example.test" to FunctionInfo(
                    fqName = "com.example.test",
                    status = "analyzed",
                    accessTree = "seq\n|-> launch",
                ),
            ),
            findings = listOf(
                MhpFinding(
                    ruleId = "POSSIBLE_DATA_RACE",
                    severity = "warning",
                    variable = VariableInfo(
                        accessPath = "counter",
                        fqNames = listOf("com.example.counter"),
                    ),
                    functionFqName = "com.example.test",
                    first = AccessInfo(
                        message = "Possible data race on 'counter': accessed in the current coroutine context",
                        location = LocationInfo(file = "/src/Test.kt", startLine = 10, startColumn = 5, endLine = 10, endColumn = 12),
                        trace = listOf(TraceEntry(description = "Test.kt:10:5", location = LocationInfo(file = "/src/Test.kt", startLine = 8, startColumn = 1, endLine = 8, endColumn = 20))),
                        scope = ScopeInfo(kind = "defined", rendered = "defined (Test.kt:5:1)"),
                        context = ContextInfo(kind = "current", rendered = "accessed in the current coroutine context"),
                    ),
                    second = AccessInfo(
                        message = "Possible data race on 'counter': accessed in the current coroutine context",
                        location = LocationInfo(file = "/src/Test.kt", startLine = 14, startColumn = 5, endLine = 14, endColumn = 12),
                        trace = listOf(TraceEntry("Test.kt:14:5")),
                        scope = ScopeInfo(kind = "defined", rendered = "defined (Test.kt:5:1)"),
                        context = ContextInfo(kind = "current", rendered = "accessed in the current coroutine context"),
                    ),
                ),
            ),
            warnings = emptyList(),
            summary = MhpSummary(
                totalFindings = 1,
                totalWarnings = 0,
                functionsAnalyzed = 1,
                functionsSkipped = 0,
                functionsFailed = 0,
            ),
        )

        MhpReportWriter.writeReport(file, report)

        val content = file.readText()
        val json = Json.parseToJsonElement(content).jsonObject

        val findings = json["findings"]?.jsonArray
        requireNotNull(findings)
        assertEquals(1, findings.size)

        val finding = findings[0].jsonObject
        assertEquals("POSSIBLE_DATA_RACE", finding["ruleId"]?.jsonPrimitive?.content)
        assertEquals("warning", finding["severity"]?.jsonPrimitive?.content)
        assertEquals("counter", finding["variable"]?.jsonObject?.get("accessPath")?.jsonPrimitive?.content)
        assertEquals("com.example.counter", finding["variable"]?.jsonObject?.get("fqNames")?.jsonArray?.get(0)?.jsonPrimitive?.content)
        assertEquals("com.example.test", finding["functionFqName"]?.jsonPrimitive?.content)

        val first = finding["first"]?.jsonObject
        requireNotNull(first)
        val firstLocation = first["location"]?.jsonObject
        requireNotNull(firstLocation)
        assertEquals(10, firstLocation["startLine"]?.jsonPrimitive?.content?.toInt())
        assertEquals(10, firstLocation["endLine"]?.jsonPrimitive?.content?.toInt())
        assertEquals(12, firstLocation["endColumn"]?.jsonPrimitive?.content?.toInt())
        assertEquals("/src/Test.kt", firstLocation["file"]?.jsonPrimitive?.content)
        assertEquals("defined", first["scope"]?.jsonObject?.get("kind")?.jsonPrimitive?.content)

        val firstTrace = first["trace"]?.jsonArray
        requireNotNull(firstTrace)
        assertEquals(1, firstTrace.size)
        val firstTraceEntry = firstTrace[0].jsonObject
        assertEquals("Test.kt:10:5", firstTraceEntry["description"]?.jsonPrimitive?.content)
        val traceLocation = firstTraceEntry["location"]?.jsonObject
        requireNotNull(traceLocation)
        assertEquals("/src/Test.kt", traceLocation["file"]?.jsonPrimitive?.content)
        assertEquals(8, traceLocation["startLine"]?.jsonPrimitive?.content?.toInt())
        assertEquals(8, traceLocation["endLine"]?.jsonPrimitive?.content?.toInt())

        val second = finding["second"]?.jsonObject
        requireNotNull(second)
        val secondLocation = second["location"]?.jsonObject
        requireNotNull(secondLocation)
        assertEquals(14, secondLocation["startLine"]?.jsonPrimitive?.content?.toInt())
        assertEquals(14, secondLocation["endLine"]?.jsonPrimitive?.content?.toInt())

        val secondTrace = second["trace"]?.jsonArray
        requireNotNull(secondTrace)
        assertEquals(1, secondTrace.size)
        val secondTraceEntry = secondTrace[0].jsonObject
        assertEquals("Test.kt:14:5", secondTraceEntry["description"]?.jsonPrimitive?.content)
        assertTrue(!secondTraceEntry.containsKey("location"), "Trace entry with null location should omit location key")

        val functions = json["functions"]?.jsonObject
        requireNotNull(functions)
        val func = functions["com.example.test"]?.jsonObject
        requireNotNull(func)
        assertEquals("analyzed", func["status"]?.jsonPrimitive?.content)
        assertEquals("seq\n|-> launch", func["accessTree"]?.jsonPrimitive?.content)
    }

    @Test
    fun testNullFieldsOmitted() {
        val file = File.createTempFile("mhp-report-", ".json")
        file.deleteOnExit()

        val report = MhpReport(
            tool = ToolInfo(version = "1.0-SNAPSHOT"),
            analysisTimestamp = "2026-02-19T12:00:00Z",
            functions = mapOf(
                "com.example.skipped" to FunctionInfo(
                    fqName = "com.example.skipped",
                    status = "skipped",
                    skipReason = "no body",
                ),
            ),
            findings = emptyList(),
            warnings = emptyList(),
            summary = MhpSummary(
                totalFindings = 0,
                totalWarnings = 0,
                functionsAnalyzed = 0,
                functionsSkipped = 1,
                functionsFailed = 0,
            ),
        )

        MhpReportWriter.writeReport(file, report)

        val content = file.readText()
        val json = Json.parseToJsonElement(content).jsonObject
        val func = json["functions"]?.jsonObject?.get("com.example.skipped")?.jsonObject
        requireNotNull(func)

        assertEquals("skipped", func["status"]?.jsonPrimitive?.content)
        assertEquals("no body", func["skipReason"]?.jsonPrimitive?.content)
        assertFalse(func.containsKey("accessTree"), "Null accessTree should be omitted")
        assertFalse(func.containsKey("errorKey"), "Null errorKey should be omitted")
        assertFalse(func.containsKey("errorDetail"), "Null errorDetail should be omitted")
    }

    @Test
    fun testCreatesParentDirectories() {
        val tempDir = File.createTempFile("mhp-", "-dir")
        tempDir.delete()
        val file = File(tempDir, "sub/dir/report.json")
        file.deleteOnExit()
        tempDir.deleteOnExit()

        val report = MhpReport(
            tool = ToolInfo(version = "1.0-SNAPSHOT"),
            analysisTimestamp = "2026-02-19T12:00:00Z",
            functions = emptyMap(),
            findings = emptyList(),
            warnings = emptyList(),
            summary = MhpSummary(
                totalFindings = 0,
                totalWarnings = 0,
                functionsAnalyzed = 0,
                functionsSkipped = 0,
                functionsFailed = 0,
            ),
        )

        MhpReportWriter.writeReport(file, report)

        assertTrue(file.exists(), "Report file should exist")
        val content = file.readText()
        assertTrue(content.contains("\"version\""), "Report should contain version field")

        // Clean up
        file.delete()
        file.parentFile?.delete()
        file.parentFile?.parentFile?.delete()
        tempDir.delete()
    }
}
