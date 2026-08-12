package org.jetbrains.kotlin.mhp.models

interface ResolutionEnvironment {
    fun bindingOrNull(symbol: ValueSymbol): BoundResolution<Resolution>?
}
