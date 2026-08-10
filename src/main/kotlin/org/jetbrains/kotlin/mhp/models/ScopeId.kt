package org.jetbrains.kotlin.mhp.models

data class ScopeId(
    val declaration: Location,
    val instantiation: Instantiation = Instantiation.root,
) {
    fun render(): String = "$declaration"
}
