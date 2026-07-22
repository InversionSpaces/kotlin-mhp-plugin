package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers
import org.jetbrains.kotlin.diagnostics.warning1
import org.jetbrains.kotlin.diagnostics.warning2
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtElement

object MhpDiagnostics : KtDiagnosticsContainer() {
    val POSSIBLE_DATA_RACE by warning2<KtElement, Name, String>()
    val MHP_ANALYSIS_FAILED by warning1<KtElement, String>()

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = RendererFactory

    private object RendererFactory : BaseDiagnosticRendererFactory() {
        @Suppress("ktlint:standard:property-naming")
        override val MAP by KtDiagnosticFactoryToRendererMap("MHP") {
            it.put(
                POSSIBLE_DATA_RACE,
                "Possible data race on ''{0}'': {1}",
                CommonRenderers.NAME,
                CommonRenderers.STRING,
            )
            it.put(MHP_ANALYSIS_FAILED, "MHP analysis failed: {0}", CommonRenderers.STRING)
        }
    }
}
