package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.declarations.FirFile

data class ResolvedSource(
    val source: KtSourceElement,
    val file: FirFile,
)
