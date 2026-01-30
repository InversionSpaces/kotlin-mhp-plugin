package org.example.mhp.models

sealed interface SubstitutionValue {
    data class ToParameter(val param: ParameterSymbol) : SubstitutionValue
    data class ToScope(val scope: ScopeId) : SubstitutionValue
    data class ToTree(
        val tree: AccessTree,
        val args: List<ParameterSymbol>,
    ) : SubstitutionValue

    fun toArgumentValue(): ArgumentValue? = when (this) {
        is ToParameter -> ArgumentValue.Parameter(param)
        is ToScope -> ArgumentValue.Scope(scope)
        is ToTree -> null
    }
}
