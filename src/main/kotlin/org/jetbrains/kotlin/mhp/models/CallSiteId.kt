package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol

class CallSiteId private constructor(
    val callee: FirFunctionSymbol<*>,
    val location: Location.Source,
) {
    companion object {
        internal fun create(
            callee: FirFunctionSymbol<*>,
            location: Location.Source,
        ): CallSiteId = CallSiteId(callee, location)
    }
}
