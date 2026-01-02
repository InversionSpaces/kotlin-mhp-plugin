package org.example.mhp

import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers
import org.jetbrains.kotlin.diagnostics.warning1

object MhpDiagnostics : KtDiagnosticsContainer() {
    val DEBUG_INFO by warning1<PsiElement, String>()

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = RendererFactory

    private object RendererFactory : BaseDiagnosticRendererFactory() {
        override val MAP by KtDiagnosticFactoryToRendererMap("MHP") {
            it.put(DEBUG_INFO, "{0}", CommonRenderers.STRING)
        }
    }
}