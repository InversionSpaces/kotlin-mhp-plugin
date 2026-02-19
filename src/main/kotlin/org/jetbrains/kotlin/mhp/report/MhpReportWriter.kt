package org.jetbrains.kotlin.mhp.report

import kotlinx.serialization.json.Json
import java.io.File

object MhpReportWriter {
    private val json = Json {
        prettyPrint = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun writeReport(file: File, report: MhpReport) {
        file.parentFile?.mkdirs()
        val content = json.encodeToString(MhpReport.serializer(), report)
        file.writeText(content)
    }
}
