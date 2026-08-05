package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.KtSourceElement

sealed class Location {
    data class Source(
        val source: KtSourceElement,
    ) : Location() {
        override fun toString(): String = "source(${source.startOffset}..${source.endOffset})"
    }

    data class Special(
        val name: String,
    ) : Location() {
        override fun toString(): String = name
    }
}
