package org.example.mhp.models

import org.jetbrains.kotlin.fir.declarations.utils.isLocalInFunction
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

sealed interface ValueSymbol {
    class Value(val symbol: FirValueParameterSymbol) : ValueSymbol
    class Receiver(val symbol: FirReceiverParameterSymbol) : ValueSymbol
    class Property(val symbol: FirPropertySymbol) : ValueSymbol

    fun render(): String = when (this) {
        is Value -> symbol.callableId.toString()
        is Receiver -> symbol.toString()
        is Property -> symbol.callableId?.asSingleFqName()?.asString() ?: "<anonymous>"
    }

    fun isLocalProperty(): Boolean = when (this) {
        is Property -> symbol.isLocal
        else -> false
    }

    fun isPropertyIn(properties: Set<FirPropertySymbol>): Boolean = when (this) {
        is Property -> symbol in properties
        else -> false
    }

    companion object {
        fun fromSymbol(symbol: FirValueParameterSymbol): ValueSymbol = Value(symbol)

        fun fromSymbol(symbol: FirReceiverParameterSymbol): ValueSymbol = Receiver(symbol)

        fun fromSymbol(symbol: FirPropertySymbol): ValueSymbol = Property(symbol)
    }
}
