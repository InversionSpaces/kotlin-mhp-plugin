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

    val name: Name
        get() =
            when (this) {
                is ValueParameter -> symbol.name
                is ReceiverParameter -> SpecialNames.THIS
                is PropertyReference -> symbol.name
                is ClassReference -> symbol.classId.shortClassName
                is ClassThis -> SpecialNames.THIS
            }

    fun render(): String =
        when (this) {
            is ValueParameter -> symbol.name.asString()
            is ReceiverParameter -> "this"
            is PropertyReference -> {
                val propName = symbol.name.asString()
                if (root != null) "${root.render()}.$propName" else propName
            }
            is ClassReference -> symbol.classId.shortClassName.asString()
            is ClassThis -> "this@${symbol.classId.shortClassName}"
        }

    fun fqNames(): List<String> =
        when (this) {
            is ValueParameter -> listOf(symbol.callableId.toString())
            is ReceiverParameter -> emptyList()
            is PropertyReference -> {
                val propFqName = symbol.callableId?.asSingleFqName()?.asString() ?: "<anonymous>"
                (root?.fqNames() ?: emptyList()) + propFqName
            }
            is ClassReference -> listOf(symbol.classId.asSingleFqName().asString())
            is ClassThis -> emptyList()
        }

    fun classId(session: FirSession): ClassId? =
        when (this) {
            is ValueParameter -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is ReceiverParameter -> symbol.resolvedType.fullyExpandedType(session).classId
            is PropertyReference -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is ClassReference -> symbol.classId
            is ClassThis -> symbol.classId
        }
}

sealed interface ArgumentSymbol : ValueSymbol

data class ValueParameter(
    val symbol: FirValueParameterSymbol,
) : ArgumentSymbol

data class ReceiverParameter(
    val symbol: FirReceiverParameterSymbol,
) : ArgumentSymbol

data class PropertyReference(
    val root: ValueSymbol?,
    val symbol: FirPropertySymbol,
    val instantiation: Instantiation = Instantiation.root,
) : ValueSymbol {
    override val rootSymbol: ValueSymbol get() = root?.rootSymbol ?: this
}

data class ClassReference(
    val symbol: FirClassLikeSymbol<*>,
) : ValueSymbol

data class ClassThis(
    val symbol: FirClassLikeSymbol<*>,
) : ArgumentSymbol

internal fun ValueSymbol.valueOrProperty(): ValueSymbol? = when (this) {
    is ValueParameter, is PropertyReference -> this
    else -> null
}

internal fun FirValueParameterSymbol.toArgumentSymbol(): ArgumentSymbol = ValueParameter(this)

internal fun FirReceiverParameterSymbol.toArgumentSymbol(): ArgumentSymbol = ReceiverParameter(this)

internal fun FirClassLikeSymbol<*>.toArgumentSymbol(): ArgumentSymbol = ClassThis(this)

internal fun FirThisOwnerSymbol<*>?.toArgumentSymbol(): ArgumentSymbol? =
    when (this) {
        is FirReceiverParameterSymbol -> toArgumentSymbol()
        is FirClassLikeSymbol<*> -> toArgumentSymbol()
        else -> null
    }
