package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.KtSourceElement

sealed class Location {
    // TODO: Location.Source has the same cross-file problem as ResolvedSource — scope location resolution is future work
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
