package org.example.mhp.models

data class ScopeId(
    val fileName: String,
    val line: Int,
    val column: Int,
    val child: ScopeId? = null,
) {
    fun prepend(fileName: String, line: Int, column: Int): ScopeId =
        ScopeId(fileName, line, column, child = this)

    fun render(): String {
        val builder = StringBuilder()
        var node: ScopeId? = this
        while (node != null) {
            if (node !== this) builder.append(" -> ")
            builder.append("${node.fileName}:${node.line}:${node.column}")
            node = node.child
        }

        return builder.toString()
    }

    companion object {
        val SYNTHETIC = ScopeId("<synthetic>", 0, 0)
    }
}
