package org.jetbrains.kotlin.mhp.report

data class MhpReport(
    val version: String = "1.0",
    val tool: ToolInfo,
    val analysisTimestamp: String,
    val functions: Map<String, FunctionInfo>,
    val findings: List<MhpFinding>,
    val warnings: List<MhpWarning>,
    val summary: MhpSummary,
)

data class ToolInfo(
    val name: String = "kotlin-mhp-plugin",
    val version: String,
)

data class FunctionInfo(
    val fqName: String,
    val status: String,
    val accessTree: String? = null,
    val skipReason: String? = null,
    val errorKey: String? = null,
    val errorDetail: String? = null,
)

data class MhpFinding(
    val ruleId: String,
    val severity: String,
    val variable: VariableInfo,
    val functionFqName: String,
    val first: AccessInfo,
    val second: AccessInfo,
)

data class VariableInfo(
    val accessPath: String,
    val fqNames: List<String>,
)

data class AccessInfo(
    val message: String,
    val location: LocationInfo,
    val trace: List<TraceEntry>,
    val scope: ScopeInfo,
    val context: ContextInfo,
)

data class LocationInfo(
    val file: String,
    val startLine: Int,
    val startColumn: Int,
    val endLine: Int = 0,
    val endColumn: Int = 0,
)

data class TraceEntry(
    val description: String,
    val location: LocationInfo? = null,
)

data class ScopeInfo(
    val kind: String,
    val rendered: String,
)

data class ContextInfo(
    val kind: String,
    val rendered: String,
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
