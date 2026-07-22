package org.jetbrains.kotlin.mhp

class MhpAnalysisException(
    val key: String,
    val detail: String = "",
) : IllegalStateException(if (detail.isEmpty()) key else "$key: $detail")

fun mhpError(
    key: String,
    detail: String = "",
): Nothing = throw MhpAnalysisException(key, detail)

fun <T : Any> mhpRequireNotNull(
    value: T?,
    key: String,
    detail: () -> String = { "" },
): T = value ?: throw MhpAnalysisException(key, detail())
