package org.jetbrains.kotlin.mhp.report

import org.jetbrains.kotlin.mhp.BuildConfig
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class MhpFindingsCollector {
    private val pluginVersion: String = BuildConfig.MHP_PLUGIN_VERSION

    private val findings = mutableListOf<MhpFinding>()
    private val warnings = mutableListOf<MhpWarning>()
    private val functions = mutableMapOf<String, FunctionInfo>()
    private var functionsAnalyzed = 0
    private var functionsSkipped = 0
    private var functionsFailed = 0

    @Synchronized
    fun addFinding(finding: MhpFinding) {
        findings.add(finding)
    }

    @Synchronized
    fun addWarning(functionFqName: String, key: String, detail: String) {
        warnings.add(MhpWarning(key = key, detail = detail, functionFqName = functionFqName))
    }

    @Synchronized
    fun addFunctionAnalyzed(fqName: String, name: String, accessTree: String) {
        functionsAnalyzed++
        functions.putIfAbsent(
            fqName,
            FunctionInfo(
                name = name,
                fqName = fqName,
                status = "analyzed",
                accessTree = accessTree,
            ),
        )
    }

    @Synchronized
    fun addFunctionSkipped(fqName: String, name: String, reason: String) {
        functionsSkipped++
        functions.putIfAbsent(
            fqName,
            FunctionInfo(
                name = name,
                fqName = fqName,
                status = "skipped",
                skipReason = reason,
            ),
        )
    }

    @Synchronized
    fun addFunctionFailed(fqName: String, name: String, errorKey: String, errorDetail: String) {
        functionsFailed++
        functions.putIfAbsent(
            fqName,
            FunctionInfo(
                name = name,
                fqName = fqName,
                status = "failed",
                errorKey = errorKey,
                errorDetail = errorDetail,
            ),
        )
    }

    @Synchronized
    fun buildReport(): MhpReport {
        val timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now().atOffset(ZoneOffset.UTC))
        return MhpReport(
            tool = ToolInfo(version = pluginVersion),
            analysisTimestamp = timestamp,
            functions = functions.toMap(),
            findings = findings.toList(),
            warnings = warnings.toList(),
            summary = MhpSummary(
                totalFindings = findings.size,
                totalWarnings = warnings.size,
                functionsAnalyzed = functionsAnalyzed,
                functionsSkipped = functionsSkipped,
                functionsFailed = functionsFailed,
            ),
        )
    }
}
