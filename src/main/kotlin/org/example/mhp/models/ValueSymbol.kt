package org.example.mhp.models

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

sealed interface ValueSymbol {
    data class Value(val symbol: FirValueParameterSymbol) : ValueSymbol
    data class Receiver(val symbol: FirReceiverParameterSymbol) : ValueSymbol
    data class Property(val symbol: FirPropertySymbol) : ValueSymbol

    val source: KtSourceElement?
        get() = when (this) {
            is Value -> symbol.source
            is Receiver -> symbol.source
            is Property -> symbol.source
        }

    val name: Name
        get() = when (this) {
            is Value -> symbol.name
            is Receiver -> SpecialNames.THIS
            is Property -> symbol.name
        }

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
