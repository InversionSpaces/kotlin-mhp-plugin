package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol

class CallSiteId private constructor(
    val callee: FirFunctionSymbol<*>,
    val location: Location,
) {
    companion object {
        internal fun create(
            callee: FirFunctionSymbol<*>,
            location: Location,
        ): CallSiteId = CallSiteId(callee, location)
    }
}
