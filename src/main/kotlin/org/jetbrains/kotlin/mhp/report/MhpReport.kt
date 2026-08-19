package org.jetbrains.kotlin.mhp.report

import org.jetbrains.kotlin.mhp.models.AccessType

data class MhpReport(
    val version: String = "1.0",
    val tool: ToolInfo,
    val analysisTimestamp: String,
    val functions: List<FunctionInfo>,
    val warnings: List<MhpWarning>,
    val summary: MhpSummary,
)

data class ToolInfo(
    val name: String = "kotlin-mhp-plugin",
    val version: String,
)

data class FunctionInfo(
    val fqName: String,
    val location: LocationInfo? = null,
    val status: String,
    val findings: List<MhpFinding> = emptyList(),
    val accessTree: String? = null,
    val skipReason: String? = null,
    val errorKey: String? = null,
    val errorDetail: String? = null,
)

data class MhpFinding(
    val ruleId: String,
    val severity: String,
    val variable: VariableInfo,
    val first: AccessInfo,
    val second: AccessInfo,
)

data class VariableInfo(
    val accessPath: String,
    val fqNames: List<String>,
    val type: String = "<unknown>",
)

data class AccessInfo(
    val accessType: AccessType,
    val location: LocationInfo,
    val trace: List<TraceEntry>,
    val scope: String,
    val context: String,
)

data class LocationInfo(
    val file: String,
    val startLine: Int,
    val startColumn: Int,
    val endLine: Int,
    val endColumn: Int,
)

data class TraceEntry(
    val action: String,
    val location: LocationInfo? = null,
)

data class MhpWarning(
    val key: String,
    val detail: String,
)

data class MhpSummary(
    val totalFindings: Int,
    val totalWarnings: Int,
    val functionsAnalyzed: Int,
    val functionsSkipped: Int,
    val functionsFailed: Int,
)
