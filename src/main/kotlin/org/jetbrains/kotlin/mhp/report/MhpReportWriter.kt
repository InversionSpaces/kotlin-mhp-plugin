package org.jetbrains.kotlin.mhp.report

import java.io.File

object MhpReportWriter {
    fun writeReport(
        file: File,
        report: MhpReport,
    ) {
        file.parentFile?.mkdirs()
        file.writeText(report.toJson())
    }
}

private fun MhpReport.toJson(): String = jsonObject { write(this@toJson) }

private fun JsonBuilder.write(report: MhpReport) {
    "version" string report.version
    "tool" obj { write(report.tool) }
    "analysisTimestamp" string report.analysisTimestamp
    "functions" array {
        for (func in report.functions) {
            obj { write(func) }
        }
    }
    "warnings" array {
        for (warning in report.warnings) {
            obj { write(warning) }
        }
    }
    "summary" obj { write(report.summary) }
}

private fun JsonBuilder.write(tool: ToolInfo) {
    "name" string tool.name
    "version" string tool.version
}

private fun JsonBuilder.write(func: FunctionInfo) {
    "fqName" string func.fqName
    func.location?.let { "location" obj { write(it) } }
    "status" string func.status
    "findings" array {
        for (finding in func.findings) {
            obj { write(finding) }
        }
    }
    func.accessTree?.let { "accessTree" string it }
    func.skipReason?.let { "skipReason" string it }
    func.errorKey?.let { "errorKey" string it }
    func.errorDetail?.let { "errorDetail" string it }
}

private fun JsonBuilder.write(finding: MhpFinding) {
    "ruleId" string finding.ruleId
    "severity" string finding.severity
    "variable" obj { write(finding.variable) }
    "first" obj { write(finding.first) }
    "second" obj { write(finding.second) }
}

private fun JsonBuilder.write(variable: VariableInfo) {
    "accessPath" string variable.accessPath
    "fqNames" stringArray variable.fqNames
    "type" string variable.type
}

private fun JsonBuilder.write(info: AccessInfo) {
    "accessType" string info.accessType.name
    "location" obj { write(info.location) }
    "trace" array {
        for (entry in info.trace) {
            obj { write(entry) }
        }
    }
    "scope" string info.scope
    "context" string info.context
}

private fun JsonBuilder.write(location: LocationInfo) {
    "file" string location.file
    "startLine" int location.startLine
    "startColumn" int location.startColumn
    "endLine" int location.endLine
    "endColumn" int location.endColumn
}

private fun JsonBuilder.write(entry: TraceEntry) {
    "action" string entry.action
    entry.location?.let { "location" obj { write(it) } }
}

private fun JsonBuilder.write(warning: MhpWarning) {
    "key" string warning.key
    "detail" string warning.detail
}

private fun JsonBuilder.write(summary: MhpSummary) {
    "totalFindings" int summary.totalFindings
    "totalWarnings" int summary.totalWarnings
    "functionsAnalyzed" int summary.functionsAnalyzed
    "functionsSkipped" int summary.functionsSkipped
    "functionsFailed" int summary.functionsFailed
}

private class JsonBuilder(
    private val sb: StringBuilder,
    private var indent: Int,
) {
    private var needsComma = false

    private fun comma() {
        if (needsComma) sb.append(",")
        sb.append("\n")
        repeat(indent) { sb.append("  ") }
        needsComma = true
    }

    infix fun String.string(value: String) {
        comma()
        sb
            .append("\"")
            .append(escapeJson(this))
            .append("\": \"")
            .append(escapeJson(value))
            .append("\"")
    }

    infix fun String.int(value: Int) {
        comma()
        sb
            .append("\"")
            .append(escapeJson(this))
            .append("\": ")
            .append(value)
    }

    infix fun String.boolean(value: Boolean) {
        comma()
        sb
            .append("\"")
            .append(escapeJson(this))
            .append("\": ")
            .append(value)
    }

    infix fun String.obj(block: JsonBuilder.() -> Unit) {
        comma()
        sb.append("\"").append(escapeJson(this)).append("\": ")
        writeObject(sb, indent, block)
    }

    infix fun String.array(block: JsonArrayBuilder.() -> Unit) {
        comma()
        sb.append("\"").append(escapeJson(this)).append("\": ")
        writeArray(sb, indent, block)
    }

    infix fun String.stringArray(values: List<String>) {
        comma()
        sb.append("\"").append(escapeJson(this)).append("\": [")
        values.forEachIndexed { index, value ->
            if (index > 0) sb.append(",")
            sb.append("\n")
            repeat(indent + 1) { sb.append("  ") }
            sb.append("\"").append(escapeJson(value)).append("\"")
        }
        sb.append("\n")
        repeat(indent) { sb.append("  ") }
        sb.append("]")
    }
}

private class JsonArrayBuilder(
    private val sb: StringBuilder,
    private var indent: Int,
) {
    private var needsComma = false

    private fun comma() {
        if (needsComma) sb.append(",")
        sb.append("\n")
        repeat(indent) { sb.append("  ") }
        needsComma = true
    }

    fun obj(block: JsonBuilder.() -> Unit) {
        comma()
        writeObject(sb, indent, block)
    }
}

private fun writeObject(
    sb: StringBuilder,
    parentIndent: Int,
    block: JsonBuilder.() -> Unit,
) {
    sb.append("{")
    val builder = JsonBuilder(sb, parentIndent + 1)
    builder.block()
    sb.append("\n")
    repeat(parentIndent) { sb.append("  ") }
    sb.append("}")
}

private fun writeArray(
    sb: StringBuilder,
    parentIndent: Int,
    block: JsonArrayBuilder.() -> Unit,
) {
    sb.append("[")
    val builder = JsonArrayBuilder(sb, parentIndent + 1)
    builder.block()
    sb.append("\n")
    repeat(parentIndent) { sb.append("  ") }
    sb.append("]")
}

private fun jsonObject(block: JsonBuilder.() -> Unit): String {
    val sb = StringBuilder()
    writeObject(sb, 0, block)
    sb.append("\n")
    return sb.toString()
}

private fun escapeJson(value: String): String =
    buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else ->
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
            }
        }
    }
