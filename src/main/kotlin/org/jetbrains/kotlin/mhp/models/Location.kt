package org.jetbrains.kotlin.mhp.models

sealed class Location {
    data class Source(
        val fileName: String,
        val line: Int,
        val column: Int
    ) : Location() {
        override fun toString(): String = "$fileName:$line:$column"
    }
    data class Special(val name: String) : Location() {
        override fun toString(): String = name
    }
}