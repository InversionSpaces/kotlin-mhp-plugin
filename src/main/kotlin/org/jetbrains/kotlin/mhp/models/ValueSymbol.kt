package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

sealed interface ValueSymbol {
    val rootSymbol: ValueSymbol get() = this

    data class Value(
        val symbol: FirValueParameterSymbol,
    ) : ValueSymbol

    data class Receiver(
        val symbol: FirReceiverParameterSymbol,
    ) : ValueSymbol

    data class Property(
        val root: ValueSymbol?,
        val symbol: FirPropertySymbol,
    ) : ValueSymbol {
        override val rootSymbol: ValueSymbol by lazy { root?.rootSymbol ?: this }
    }

    data class ClassRef(
        val symbol: FirClassLikeSymbol<*>,
    ) : ValueSymbol

    data class ClassThis(
        val symbol: FirClassLikeSymbol<*>,
    ) : ValueSymbol

    val name: Name
        get() =
            when (this) {
                is Value -> symbol.name
                is Receiver -> SpecialNames.THIS
                is Property -> symbol.name
                is ClassRef -> symbol.classId.shortClassName
                is ClassThis -> SpecialNames.THIS
            }

    fun render(): String =
        when (this) {
            is Value -> symbol.name.asString()
            is Receiver -> "this"
            is Property -> {
                val propName = symbol.name.asString()
                if (root != null) "${root.render()}.$propName" else propName
            }
            is ClassRef -> symbol.classId.shortClassName.asString()
            is ClassThis -> "this@${symbol.classId.shortClassName}"
        }

    fun fqNames(): List<String> =
        when (this) {
            is Value -> listOf(symbol.callableId.toString())
            is Receiver -> emptyList()
            is Property -> {
                val propFqName = symbol.callableId?.asSingleFqName()?.asString() ?: "<anonymous>"
                (root?.fqNames() ?: emptyList()) + propFqName
            }
            is ClassRef -> listOf(symbol.classId.asSingleFqName().asString())
            is ClassThis -> emptyList()
        }

    fun isPropertyIn(properties: Set<FirPropertySymbol>): Boolean =
        when (this) {
            is Property -> root?.isPropertyIn(properties) ?: (symbol in properties)
            is Value, is Receiver, is ClassRef, is ClassThis -> false
        }

    fun classId(session: FirSession): ClassId? =
        when (this) {
            is Value -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is Receiver -> symbol.resolvedType.fullyExpandedType(session).classId
            is Property -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is ClassRef -> symbol.classId
            is ClassThis -> symbol.classId
        }

    companion object {
        fun fromSymbol(symbol: FirReceiverParameterSymbol): ValueSymbol = Receiver(symbol)

        fun fromSymbol(symbol: FirClassLikeSymbol<*>): ValueSymbol = ClassThis(symbol)

        fun fromSymbol(symbol: FirThisOwnerSymbol<*>?): ValueSymbol? =
            when (symbol) {
                is FirReceiverParameterSymbol -> fromSymbol(symbol)
                is FirClassLikeSymbol<*> -> fromSymbol(symbol)
                else -> null
            }

        fun rootProperty(symbol: FirPropertySymbol): ValueSymbol = Property(null, symbol)
    }
}
