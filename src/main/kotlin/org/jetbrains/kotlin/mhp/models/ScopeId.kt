package org.jetbrains.kotlin.mhp.models

data class ScopeId(
    val declaration: Location,
    val instantiation: Instantiation = Instantiation.root,
) {
    fun prependCallSite(location: Location): ScopeId =
        copy(instantiation = instantiation.prepend(Token.CallSite(location)))

    fun render(): String = "$declaration"
}
