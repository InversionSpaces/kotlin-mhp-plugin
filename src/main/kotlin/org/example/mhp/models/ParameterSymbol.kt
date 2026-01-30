package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

sealed interface ParameterSymbol {
    class Value(val symbol: FirValueParameterSymbol) : ParameterSymbol
    class Receiver(val symbol: FirReceiverParameterSymbol) : ParameterSymbol

    fun render(): String = when (this) {
        is Value -> symbol.callableId.toString()
        is Receiver -> symbol.toString()
    }

    companion object {
        fun fromSymbol(symbol: FirValueParameterSymbol): ParameterSymbol = Value(symbol)

        fun fromSymbol(symbol: FirReceiverParameterSymbol): ParameterSymbol = Receiver(symbol)
    }
}
