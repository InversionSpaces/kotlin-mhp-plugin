package org.jetbrains.kotlin.mhp.report

import org.jetbrains.kotlin.mhp.BuildConfig
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class MhpFindingsCollector {
    private val pluginVersion: String = BuildConfig.MHP_PLUGIN_VERSION

    private val warnings = mutableListOf<MhpWarning>()
    private val functions = mutableListOf<FunctionInfo>()
    private var functionsAnalyzed = 0
    private var functionsSkipped = 0
    private var functionsFailed = 0

    @Synchronized
    fun addWarning(
        key: String,
        detail: String,
    ) {
        warnings.add(MhpWarning(key = key, detail = detail))
    }

    @Synchronized
    fun addFunction(info: FunctionInfo) {
        functions.add(info)
        when (info.status) {
            "analyzed" -> functionsAnalyzed++
            "skipped" -> functionsSkipped++
            "failed" -> functionsFailed++
        }
    }

    @Synchronized
    fun buildReport(): MhpReport {
        val timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now().atOffset(ZoneOffset.UTC))
        return MhpReport(
            tool = ToolInfo(version = pluginVersion),
            analysisTimestamp = timestamp,
            functions = functions.toList(),
            warnings = warnings.toList(),
            summary =
                MhpSummary(
                    totalFindings = functions.sumOf { it.findings.size },
                    totalWarnings = warnings.size,
                    functionsAnalyzed = functionsAnalyzed,
                    functionsSkipped = functionsSkipped,
                    functionsFailed = functionsFailed,
                ),
        )
    }
}
