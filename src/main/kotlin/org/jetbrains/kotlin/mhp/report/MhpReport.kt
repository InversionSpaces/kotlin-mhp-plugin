package org.jetbrains.kotlin.mhp.report

import kotlinx.serialization.Serializable

@Serializable
data class MhpReport(
    val version: String = "1.0",
    val tool: ToolInfo,
    val analysisTimestamp: String,
    val functions: Map<String, FunctionInfo>,
    val findings: List<MhpFinding>,
    val summary: MhpSummary,
)

@Serializable
data class ToolInfo(
    val name: String = "kotlin-mhp-plugin",
    val version: String,
)

@Serializable
data class FunctionInfo(
    val name: String,
    val fqName: String,
    val status: String,
    val accessTree: String? = null,
    val skipReason: String? = null,
    val error: String? = null,
)

@Serializable
data class MhpFinding(
    val ruleId: String,
    val severity: String,
    val variable: VariableInfo,
    val functionFqName: String,
    val first: AccessInfo,
    val second: AccessInfo,
)

@Serializable
data class VariableInfo(
    val name: String,
    val fqName: String,
    val rendered: String,
)

@Serializable
data class AccessInfo(
    val message: String,
    val location: LocationInfo,
    val trace: List<TraceEntry>,
    val scope: ScopeInfo,
    val context: ContextInfo,
)

@Serializable
data class LocationInfo(
    val file: String,
    val startLine: Int,
    val startColumn: Int,
)

@Serializable
data class TraceEntry(
    val description: String,
)

@Serializable
data class ScopeInfo(
    val kind: String,
    val rendered: String,
)

@Serializable
data class ContextInfo(
    val kind: String,
    val rendered: String,
)

@Serializable
data class MhpAnalysisError(
    val functionFqName: String,
    val functionName: String,
    val message: String,
)

@Serializable
data class MhpSummary(
    val totalFindings: Int,
    val functionsAnalyzed: Int,
    val functionsSkipped: Int,
    val functionsFailed: Int,
)
