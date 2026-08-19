package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.FirValueParameter
import org.jetbrains.kotlin.fir.expressions.FirCallableReferenceAccess
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirIncrementDecrementExpression
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirVariableAssignment
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.resolvedArgumentMapping
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.expressions.unwrapExpression
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.resolve.toClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertyAccessorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.mhp.analysis.isDynamicCoroutineContext
import org.jetbrains.kotlin.mhp.mhpRequireNotNull
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.ExpressionValue
import org.jetbrains.kotlin.mhp.models.LocatedValue
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.ParameterSymbol
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.buildCallArgumentMapping
import org.jetbrains.kotlin.mhp.models.toArgumentSymbol
import org.jetbrains.kotlin.mhp.visitor.VisitResult.ExpressionResult

internal class CallAccessBuilder(
    private val session: FirSession,
    private val buildExpression: (FirExpression, AccessType?) -> ExpressionResult,
    private val sourceLocation: (FirElement) -> Location.Source,
) {
    fun buildImplicitInvoke(call: FirImplicitInvokeCall): ExpressionResult {
        val callArgs = visitCallArguments(call)
        val child = callArgs.dispatchSymbol?.let {
            AccessTree.invoke(
                it,
                callArgs.positionalValues,
                location = sourceLocation(call),
            )
        } ?: AccessTree.access(callArgs.positionalValues, AccessType.UNKNOWN)
        val result = AccessTree.seq(callArgs.allArgTrees + listOf(child))

        return VisitResult.unhandled(result)
    }

    fun buildFunctionCall(call: FirFunctionCall): ExpressionResult {
        val callArgs = visitCallArguments(call)
        val callee = mhpRequireNotNull(
            call.calleeReference.toResolvedFunctionSymbol(),
            "NO_RESOLVED_CALLEE",
        )

        val resultTree = if (callee is FirConstructorSymbol) {
            AccessTree.seq(callArgs.allArgTrees)
        } else {
            val mapping = mhpRequireNotNull(
                call.resolvedArgumentMapping,
                "NO_RESOLVED_ARGUMENT_MAPPING",
            )
            val arguments = buildArgumentMapping(
                callee = callee,
                extension = callArgs.extension,
                dispatch = callArgs.dispatch,
                valueArguments = callArgs.valueArguments(mapping),
            )
            val callTree = AccessTree.call(
                callee,
                arguments,
                sourceLocation(call),
            )
            AccessTree.seq(callArgs.allArgTrees + listOf(callTree))
        }

        return if (call.isDynamicCoroutineContext(session)) {
            val context = ExpressionValue(call, sourceLocation(call))
            VisitResult.expression(resultTree, ArgumentValue.Value(context))
        } else {
            VisitResult.unhandled(resultTree)
        }
    }

    fun buildCallableReference(reference: FirCallableReferenceAccess): ExpressionResult {
        val dispatchResult = reference.dispatchReceiver?.let { buildExpression(it, AccessType.READ) }
        val extensionResult = reference.extensionReceiver?.let { buildExpression(it, AccessType.READ) }
        val receiverTrees = listOfNotNull(
            dispatchResult?.tree,
            extensionResult?.tree,
        )
        val receiverTree = AccessTree.seq(receiverTrees)

        val calleeSymbol = reference.toResolvedCallableSymbol()
        if (calleeSymbol !is FirFunctionSymbol<*> || calleeSymbol is FirConstructorSymbol) {
            return VisitResult.unhandled(receiverTree)
        }

        val implicitDispatch = calleeSymbol
            .takeIf { reference.explicitReceiver == null }
            ?.dispatchParameterOrNull()
            ?.let { ArgumentValue.Value(it) }
        val dispatch = (dispatchResult?.value ?: implicitDispatch)?.let { LocatedValue(it) }
        val extension = extensionResult?.value?.let { LocatedValue(it) }

        val arguments = buildArgumentMapping(calleeSymbol, extension, dispatch)
        val callTree = AccessTree.call(
            calleeSymbol,
            arguments,
            sourceLocation(reference),
        )
        val parameters = buildList {
            if (dispatch == null) {
                calleeSymbol.dispatchParameterOrNull()?.let(::add)
            }
            if (extension == null) {
                calleeSymbol.extensionParameterOrNull()?.let(::add)
            }
            calleeSymbol.valueParameterSymbols.mapTo(this) { it.toArgumentSymbol() }
        }

        return VisitResult.expression(
            receiverTree,
            ArgumentValue.Tree(callTree, parameters),
        )
    }

    fun buildExtensionPropertyGetter(
        access: FirPropertyAccessExpression,
        property: FirPropertySymbol,
    ): ExpressionResult {
        val getter = mhpRequireNotNull(property.getterSymbol, "NO_PROPERTY_GETTER") {
            property.callableId.toString()
        }
        val receivers = access.visitPropertyReceivers()
        val call = access.buildPropertyAccessorCall(property, getter, receivers)

        return VisitResult.unhandled(AccessTree.seq(receivers.trees + call))
    }

    fun buildExtensionPropertyAssignmentOrNull(assignment: FirVariableAssignment): VisitResult? {
        val (access, property) = assignment.lValue.extensionPropertyAccessOrNull() ?: return null
        val setter = mhpRequireNotNull(property.setterSymbol, "NO_PROPERTY_SETTER") {
            property.callableId.toString()
        }
        val receivers = access.visitPropertyReceivers()
        val value = buildExpression(assignment.rValue, AccessType.READ)
        val valueArgument = assignment.rValue.toLocatedValue(value.value)
        val valueParameter = setter.valueParameterSymbols.single().toArgumentSymbol()
        val call = access.buildPropertyAccessorCall(
            property,
            setter,
            receivers,
            valueArguments = listOf(valueParameter to valueArgument),
        )
        return VisitResult.statement(AccessTree.seq(receivers.trees + value.tree + call))
    }

    fun buildExtensionPropertyIncrementOrNull(expression: FirIncrementDecrementExpression): VisitResult? {
        val (access, property) = expression.expression.extensionPropertyAccessOrNull() ?: return null
        val getter = mhpRequireNotNull(property.getterSymbol, "NO_PROPERTY_GETTER") {
            property.callableId.toString()
        }
        val setter = mhpRequireNotNull(property.setterSymbol, "NO_PROPERTY_SETTER") {
            property.callableId.toString()
        }
        val receivers = access.visitPropertyReceivers()
        val getterCall = access.buildPropertyAccessorCall(property, getter, receivers)
        val valueParameter = setter.valueParameterSymbols.single().toArgumentSymbol()
        val setterCall = access.buildPropertyAccessorCall(
            property,
            setter,
            receivers,
            valueArguments = listOf(valueParameter to LocatedValue.unhandled),
        )
        return VisitResult.unhandled(AccessTree.seq(receivers.trees + getterCall + setterCall))
    }

    private fun visitCallArguments(call: FirFunctionCall): CallArguments =
        CallArguments(
            positional = call.arguments.map { it.toCallArgument() },
            extensionArgument = call.extensionReceiver?.toCallArgument(),
            dispatchArgument = call.dispatchReceiver?.toCallArgument(),
        )

    private fun FirExpression.toCallArgument(): CallArgument {
        val result = buildExpression(this, null)
        return CallArgument(this, LocatedValue(result.value, sourceLocation(this)), result.tree)
    }

    private fun FirExpression.extensionPropertyAccessOrNull(): ExtensionPropertyAccess? {
        val access = unwrapExpression() as? FirPropertyAccessExpression ?: return null
        val symbol = access.toResolvedCallableSymbol() as? FirPropertySymbol ?: return null
        return symbol
            .takeIf { it.receiverParameterSymbol != null }
            ?.let { ExtensionPropertyAccess(access, it) }
    }

    private fun FirPropertyAccessExpression.visitPropertyReceivers(): PropertyReceivers =
        PropertyReceivers(
            extension = extensionReceiver?.toCallArgument(),
            dispatch = dispatchReceiver?.toCallArgument(),
        )

    private fun FirPropertyAccessExpression.buildPropertyAccessorCall(
        property: FirPropertySymbol,
        accessor: FirPropertyAccessorSymbol,
        receivers: PropertyReceivers,
        valueArguments: List<Pair<ParameterSymbol, LocatedValue>> = emptyList(),
    ): AccessTree =
        AccessTree.call(
            accessor,
            buildCallArgumentMapping {
                receivers.extension?.argument?.let { put(property.extensionParameter(), it) }
                receivers.dispatch?.argument?.let { put(property.dispatchParameter(), it) }
                valueArguments.forEach { (parameter, argument) -> put(parameter, argument) }
            },
            sourceLocation(this),
        )

    private fun FirExpression.toLocatedValue(value: ArgumentValue): LocatedValue =
        LocatedValue(value, sourceLocation(this))

    private fun buildArgumentMapping(
        callee: FirFunctionSymbol<*>,
        extension: LocatedValue?,
        dispatch: LocatedValue?,
        valueArguments: List<Pair<ParameterSymbol, LocatedValue>> = emptyList(),
    ): CallArgumentMapping =
        buildCallArgumentMapping {
            extension?.let { put(callee.extensionParameter(), it) }
            dispatch?.let { put(callee.dispatchParameter(), it) }
            valueArguments.forEach { (parameter, argument) -> put(parameter, argument) }
        }

    private fun FirCallableSymbol<*>.extensionParameter(): ParameterSymbol =
        mhpRequireNotNull(
            extensionParameterOrNull(),
            "NO_RECEIVER_PARAMETER",
        ) { callableId.toString() }

    private fun FirCallableSymbol<*>.extensionParameterOrNull(): ParameterSymbol? =
        receiverParameterSymbol?.toArgumentSymbol()

    private fun FirCallableSymbol<*>.dispatchParameter(): ParameterSymbol {
        val classTag = mhpRequireNotNull(
            containingClassLookupTag(),
            "NO_CONTAINING_CLASS",
        ) { callableId.toString() }
        val classSymbol = mhpRequireNotNull(
            classTag.toClassLikeSymbol(session),
            "UNRESOLVED_CLASS_SYMBOL",
        ) { callableId.toString() }

        return classSymbol.toArgumentSymbol()
    }

    private fun FirCallableSymbol<*>.dispatchParameterOrNull(): ParameterSymbol? =
        containingClassLookupTag()?.toClassLikeSymbol(session)?.toArgumentSymbol()

    private data class CallArgument(
        val expression: FirExpression,
        val argument: LocatedValue,
        val tree: AccessTree,
    )

    private data class PropertyReceivers(
        val extension: CallArgument?,
        val dispatch: CallArgument?,
    ) {
        val trees: List<AccessTree> = listOfNotNull(extension?.tree, dispatch?.tree)
    }

    private data class ExtensionPropertyAccess(
        val expression: FirPropertyAccessExpression,
        val property: FirPropertySymbol,
    )

    private class CallArguments(
        positional: List<CallArgument>,
        private val extensionArgument: CallArgument?,
        private val dispatchArgument: CallArgument?,
    ) {
        private val byExpression: Map<FirExpression, LocatedValue> =
            positional.associate { it.expression to it.argument }

        private val all: List<CallArgument> =
            listOfNotNull(extensionArgument, dispatchArgument) + positional

        val extension: LocatedValue? get() = extensionArgument?.argument

        val dispatch: LocatedValue? get() = dispatchArgument?.argument

        val dispatchSymbol: ValueSymbol? get() = (dispatch?.value as? ArgumentValue.Value)?.symbol

        val positionalValues: List<LocatedValue> = positional.map { it.argument }

        val allArgTrees: List<AccessTree> = all.map { it.tree }

        fun valueArguments(mapping: Map<FirExpression, FirValueParameter>): List<Pair<ParameterSymbol, LocatedValue>> =
            mapping.map { (expression, parameter) ->
                parameter.symbol.toArgumentSymbol() to (byExpression[expression] ?: LocatedValue.unhandled)
            }
    }
}
