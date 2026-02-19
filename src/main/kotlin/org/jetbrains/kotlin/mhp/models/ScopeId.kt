package org.jetbrains.kotlin.mhp.models

data class ScopeId(
    val defLoc: Location,
    val child: ScopeId? = null,
) {
    fun prepend(loc: Location): ScopeId =
        ScopeId(loc, child = this)

    fun render(): String {
        val builder = StringBuilder()
        var node: ScopeId? = this
        while (node != null) {
            if (node !== this) builder.append(" -> ")
            builder.append("${node.defLoc}")
            node = node.child
        }

        return builder.toString()
    }
}
