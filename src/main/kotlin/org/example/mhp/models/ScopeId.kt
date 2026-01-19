package org.example.mhp.models

data class ScopeId(
    val fileName: String,
    val line: Int,
    val column: Int,
    val child: ScopeId? = null,
) {
    fun prepend(fileName: String, line: Int, column: Int): ScopeId =
        ScopeId(fileName, line, column, child = this)
}
