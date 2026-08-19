package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.getSuperTypes
import org.jetbrains.kotlin.fir.resolve.toClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirThisOwnerSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeTypeParameterType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.functionTypeKind
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

sealed interface ValueSymbol {
    val name: Name
        get() =
            when (this) {
                is ValueParameter -> symbol.name
                is ReceiverParameter -> SpecialNames.THIS
                is PropertyReference -> symbol.name
                is SyntheticValue -> SpecialNames.NO_NAME_PROVIDED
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

            SyntheticValue.DefinedCoroutineScope -> "<defined scope>"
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

            is ExpressionValue -> emptyList()
            is ClassReference -> listOf(symbol.classId.asSingleFqName().asString())
            is ClassThis -> emptyList()
            is SyntheticValue -> emptyList()
        }

    fun classId(session: FirSession): ClassId? =
        when (this) {
            is ValueParameter -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is ReceiverParameter -> symbol.resolvedType.fullyExpandedType(session).classId
            is PropertyReference -> symbol.resolvedReturnType.fullyExpandedType(session).classId
            is SyntheticValue -> null
            is ExpressionValue -> null
            is ClassReference -> symbol.classId
            is ClassThis -> symbol.classId
        }
}

sealed interface ParameterSymbol : ValueSymbol

data class ValueParameter(
    val symbol: FirValueParameterSymbol,
) : ParameterSymbol

data class ReceiverParameter(
    val symbol: FirReceiverParameterSymbol,
) : ParameterSymbol

data class PropertyReference(
    val root: ValueSymbol?,
    val symbol: FirPropertySymbol,
) : ValueSymbol {
    val rootSymbol: ValueSymbol?
        get() = when (root) {
            is PropertyReference -> root.rootSymbol
            else -> root
        }

    fun reroot(newRoot: ValueSymbol): PropertyReference =
        copy(root = (root as? PropertyReference)?.reroot(newRoot) ?: newRoot)

    companion object {
        fun root(symbol: FirPropertySymbol): PropertyReference = PropertyReference(null, symbol)
    }
}

sealed interface SyntheticValue : ValueSymbol {
    data object DefinedCoroutineScope : SyntheticValue

    data object InheritedCoroutineContext : SyntheticValue
}

data class ExpressionValue(
    val expression: FirExpression,
    val location: Location,
) : ValueSymbol

data class ClassReference(
    val symbol: FirClassLikeSymbol<*>,
) : ValueSymbol

data class ClassThis(
    val symbol: FirClassLikeSymbol<*>,
) : ParameterSymbol

internal fun ValueSymbol?.isFunctionalParameter(session: FirSession): Boolean {
    val parameter = this as? ParameterSymbol ?: return false
    return when (parameter) {
        is ValueParameter -> parameter.symbol.resolvedReturnType.isFunctionType(session)
        is ReceiverParameter -> parameter.symbol.resolvedType.isFunctionType(session)
        is ClassThis -> parameter.symbol.isFunctionType(session)
    }
}

private fun ConeKotlinType.isFunctionType(session: FirSession): Boolean {
    val expandedType = fullyExpandedType(session)
    if (expandedType.functionTypeKind(session, expandTypeAliases = false) != null) return true

    val typeParameter = expandedType as? ConeTypeParameterType
    if (typeParameter != null) {
        return typeParameter.lookupTag.typeParameterSymbol.resolvedBounds.any {
            it.coneType.isFunctionType(session)
        }
    }

    return expandedType.toClassLikeSymbol(session)?.isFunctionType(session) ?: false
}

private fun FirClassLikeSymbol<*>.isFunctionType(session: FirSession): Boolean {
    val superTypes = getSuperTypes(session)
    return superTypes.any { it.functionTypeKind(session) != null }
}

internal inline fun ValueSymbol.findRoot(predicate: (ValueSymbol) -> Boolean): ValueSymbol? {
    var current = this
    while (!predicate(current)) {
        if (current is PropertyReference && current.root != null) {
            current = current.root
        } else {
            return null
        }
    }

    return current
}

internal fun ValueSymbol.isNonLocal(): Boolean =
    when (this) {
        is ParameterSymbol -> true
        is PropertyReference -> when (rootSymbol) {
            is ParameterSymbol, is ClassReference, null -> true
            else -> false
        }
        else -> false
    }

internal fun FirValueParameterSymbol.toArgumentSymbol(): ParameterSymbol = ValueParameter(this)

internal fun FirReceiverParameterSymbol.toArgumentSymbol(): ParameterSymbol = ReceiverParameter(this)

internal fun FirClassLikeSymbol<*>.toArgumentSymbol(): ParameterSymbol = ClassThis(this)

internal fun FirThisOwnerSymbol<*>?.toArgumentSymbol(): ParameterSymbol? =
    when (this) {
        is FirReceiverParameterSymbol -> toArgumentSymbol()
        is FirClassLikeSymbol<*> -> toArgumentSymbol()
        else -> null
    }
