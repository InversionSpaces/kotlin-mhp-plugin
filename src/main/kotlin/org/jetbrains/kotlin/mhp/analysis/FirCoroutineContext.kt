package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.types.constructType
import org.jetbrains.kotlin.fir.types.isSubtypeOf
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.mhp.ClassNames
import org.jetbrains.kotlin.mhp.FunctionNames

fun FirExpression.isDynamicCoroutineContext(session: FirSession): Boolean {
    val contextSymbol = session.symbolProvider.getClassLikeSymbolByClassId(ClassNames.coroutineContext)
        ?: return false
    return resolvedType.isSubtypeOf(contextSymbol.constructType(), session)
}

internal fun FirExpression.isConfinedCoroutineContext(): Boolean {
    val call = this as? FirFunctionCall ?: return false
    val callee = call.calleeReference.toResolvedFunctionSymbol() ?: return false
    if (callee.callableId != FunctionNames.limitedParallelism) return false

    val parallelism = (call.arguments.firstOrNull() as? FirLiteralExpression)?.value as? Number
    return parallelism?.toInt() == 1
}
