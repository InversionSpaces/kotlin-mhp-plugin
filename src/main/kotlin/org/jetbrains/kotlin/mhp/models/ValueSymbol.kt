package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.expressions.FirExpression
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
                is SyntheticValue.FreshCoroutineScope -> SpecialNames.NO_NAME_PROVIDED
                SyntheticValue.InheritedCoroutineContext -> SpecialNames.NO_NAME_PROVIDED
                is ExpressionValue -> SpecialNames.NO_NAME_PROVIDED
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
            is SyntheticValue.FreshCoroutineScope -> location.toString()
            SyntheticValue.InheritedCoroutineContext -> "<inherited context>"
            is ExpressionValue -> location.toString()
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
            is SyntheticValue.FreshCoroutineScope -> emptyList()
            SyntheticValue.InheritedCoroutineContext -> emptyList()
            is ExpressionValue -> emptyList()
            is ClassReference -> listOf(symbol.classId.asSingleFqName().asString())
            is ClassThis -> emptyList()
        }

    fun classId(session: FirSession): ClassId? =
        when (this) {
            is ValueParameter -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is ReceiverParameter -> symbol.resolvedType.fullyExpandedType(session).classId
            is PropertyReference -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is SyntheticValue.FreshCoroutineScope -> null
            SyntheticValue.InheritedCoroutineContext -> null
            is ExpressionValue -> null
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

sealed interface SyntheticValue : ValueSymbol {
    val instantiation: Instantiation

    data class FreshCoroutineScope(
        val location: Location,
        override val instantiation: Instantiation = Instantiation.root,
    ) : SyntheticValue

    data object InheritedCoroutineContext : SyntheticValue {
        override val instantiation: Instantiation = Instantiation.root
    }
}

data class ExpressionValue(
    val expression: FirExpression,
    val location: Location,
    val instantiation: Instantiation = Instantiation.root,
) : ValueSymbol

data class ClassReference(
    val symbol: FirClassLikeSymbol<*>,
) : ValueSymbol

data class ClassThis(
    val symbol: FirClassLikeSymbol<*>,
) : ArgumentSymbol

internal fun ValueSymbol.nonSynthetic(): ValueSymbol? = when (this) {
    is SyntheticValue -> null
    else -> this
}

internal fun ValueSymbol.dynamic(): ValueSymbol? = when (this) {
    is ExpressionValue, is SyntheticValue.FreshCoroutineScope -> this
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
