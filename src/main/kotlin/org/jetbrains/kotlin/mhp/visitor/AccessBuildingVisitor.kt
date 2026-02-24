package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.mhp.mhpRequireNotNull
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AccessTreeVariants
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.Substitution
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.services.MhpAccessTreeStorage.AccessTreeResult
import org.jetbrains.kotlin.mhp.services.mhpAccessTreeStorage
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.visitor.VisitResult.ExpressionResult
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirAnonymousObjectExpression
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirBooleanOperatorExpression
import org.jetbrains.kotlin.fir.expressions.FirCallableReferenceAccess
import org.jetbrains.kotlin.fir.expressions.FirCheckNotNullCall
import org.jetbrains.kotlin.fir.expressions.FirCheckedSafeCallSubject
import org.jetbrains.kotlin.fir.expressions.FirComparisonExpression
import org.jetbrains.kotlin.fir.expressions.FirDesugaredAssignmentValueReferenceExpression
import org.jetbrains.kotlin.fir.expressions.FirDoWhileLoop
import org.jetbrains.kotlin.fir.expressions.FirElvisExpression
import org.jetbrains.kotlin.fir.expressions.FirEqualityOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirGetClassCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirIncrementDecrementExpression
import org.jetbrains.kotlin.fir.expressions.FirIntegerLiteralOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirResolvedQualifier
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirSafeCallExpression
import org.jetbrains.kotlin.fir.expressions.FirSamConversionExpression
import org.jetbrains.kotlin.fir.expressions.FirSmartCastExpression
import org.jetbrains.kotlin.fir.expressions.FirSpreadArgumentExpression
import org.jetbrains.kotlin.fir.expressions.FirStringConcatenationCall
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.expressions.FirThrowExpression
import org.jetbrains.kotlin.fir.expressions.FirTryExpression
import org.jetbrains.kotlin.fir.expressions.FirTypeOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirVarargArgumentsExpression
import org.jetbrains.kotlin.fir.expressions.FirVariableAssignment
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.FirWhileLoop
import org.jetbrains.kotlin.fir.expressions.argument
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.resolvedArgumentMapping
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.render
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.resolve.toClassSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.utils.isSuspend
import org.jetbrains.kotlin.fir.expressions.FirComponentCall
import org.jetbrains.kotlin.fir.expressions.impl.FirUnitExpression
import org.jetbrains.kotlin.fir.resolve.toClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor

class AccessBuildingVisitor(
    private val context: CheckerContext,
    private val messageCollector: MessageCollector,
    functionFqName: String,
) : FirVisitor<VisitResult, Unit>() {
    private var currentFunctionFqName: String = functionFqName

    private fun FirElement.toVisitResult(): VisitResult = accept(this@AccessBuildingVisitor, Unit)

    private fun FirExpression.toExpressionResult(): ExpressionResult {
        val res = toVisitResult()
        return res as ExpressionResult
    }

    // region Fallback

    override fun visitElement(
        element: FirElement,
        data: Unit,
    ): VisitResult {
        when (element) {
            is FirUnitExpression -> return VisitResult.empty
        }

        val className = element::class.simpleName ?: "unknown"
        return if (element is FirExpression) {
            val arg = logUnhandled("UNHANDLED_EXPRESSION", "expression", className)
            VisitResult.expression(arg)
        } else {
            logUnhandled("UNHANDLED_STATEMENT", "statement", className)
            VisitResult.empty
        }
    }

    // endregion

    // region Unwrap delegating overrides

    override fun visitSmartCastExpression(
        smartCastExpression: FirSmartCastExpression,
        data: Unit,
    ): VisitResult = smartCastExpression.originalExpression.toVisitResult()

    override fun visitCheckedSafeCallSubject(
        checkedSafeCallSubject: FirCheckedSafeCallSubject,
        data: Unit,
    ): VisitResult = checkedSafeCallSubject.originalReceiverRef.value.toVisitResult()

    override fun visitCheckNotNullCall(
        checkNotNullCall: FirCheckNotNullCall,
        data: Unit,
    ): VisitResult = checkNotNullCall.argument.toVisitResult()

    override fun visitDesugaredAssignmentValueReferenceExpression(
        desugaredAssignmentValueReferenceExpression: FirDesugaredAssignmentValueReferenceExpression,
        data: Unit,
    ): VisitResult = desugaredAssignmentValueReferenceExpression.expressionRef.value.toVisitResult()

    override fun visitSpreadArgumentExpression(
        spreadArgumentExpression: FirSpreadArgumentExpression,
        data: Unit,
    ): VisitResult = spreadArgumentExpression.expression.toVisitResult()

    // endregion

    // region Statement-level overrides

    override fun visitBlock(
        block: FirBlock,
        data: Unit,
    ): VisitResult {
        val children = block.statements.map { it.toVisitResult().tree }

        return VisitResult.unhandled(AccessTree.seq(children))
    }

    override fun visitWhileLoop(
        whileLoop: FirWhileLoop,
        data: Unit,
    ): VisitResult = visitLoopImpl(whileLoop)

    override fun visitDoWhileLoop(
        doWhileLoop: FirDoWhileLoop,
        data: Unit,
    ): VisitResult = visitLoopImpl(doWhileLoop)

    private fun visitLoopImpl(loop: FirLoop): VisitResult {
        val block = loop.block.toVisitResult().tree

        val loopLocalProperties = ScopePropertiesCollector.collect(loop.block)
        val localsSet = loopLocalProperties.map { ValueSymbol.rootProperty(it) }.toSet()
        val localsTree = AccessTree.locals(block, localsSet)

        return VisitResult.statement(AccessTree.repeat(localsTree))
    }

    override fun visitWhenExpression(
        whenExpression: FirWhenExpression,
        data: Unit,
    ): VisitResult {
        val branches = whenExpression.branches.map {
            val branchTree = it.result.toVisitResult().tree

            val branchLocalProperties = ScopePropertiesCollector.collect(it.result)
            val localsSet = branchLocalProperties.map { prop -> ValueSymbol.rootProperty(prop) }.toSet()

            AccessTree.locals(branchTree, localsSet)
        }

        return VisitResult.unhandled(AccessTree.branch(branches))
    }

    override fun visitReturnExpression(
        returnExpression: FirReturnExpression,
        data: Unit,
    ): VisitResult = returnExpression.result.toVisitResult()

    // TODO: model try/catch as branch instead of seq
    override fun visitTryExpression(
        tryExpression: FirTryExpression,
        data: Unit,
    ): VisitResult {
        val trees = buildList {
            add(tryExpression.tryBlock.toVisitResult().tree)
            tryExpression.catches.forEach {
                add(it.block.toVisitResult().tree)
            }
            tryExpression.finallyBlock?.let {
                add(it.toVisitResult().tree)
            }
        }

        return VisitResult.unhandled(AccessTree.seq(trees))
    }

    override fun visitProperty(
        property: FirProperty,
        data: Unit,
    ): VisitResult {
        val initializer = property.initializer ?: return VisitResult.empty
        return VisitResult.statement(initializer.toVisitResult().tree)
    }

    override fun visitVariableAssignment(
        variableAssignment: FirVariableAssignment,
        data: Unit,
    ): VisitResult {
        val lValueResult = variableAssignment.lValue.toExpressionResult()
        val rValueResult = variableAssignment.rValue.toVisitResult()
        val writeTree = AccessTree.access(listOf(lValueResult.value))
        return VisitResult.statement(AccessTree.seq(listOf(lValueResult.tree, rValueResult.tree, writeTree)))
    }

    // endregion

    // region Call overrides

    @OptIn(SymbolInternals::class)
    override fun visitImplicitInvokeCall(
        implicitInvokeCall: FirImplicitInvokeCall,
        data: Unit,
    ): VisitResult {
        val callArgs = visitCallArguments(implicitInvokeCall)
        val child = callArgs.dispatchSymbol?.let {
            AccessTree.invoke(it, callArgs.argValues)
        } ?: AccessTree.access(callArgs.argValues)
        val meta = AccessTree.meta(child, callArgs.inliningSources)
        val result = AccessTree.seq(callArgs.allArgTrees + listOf(meta))

        return VisitResult.unhandled(result)
    }

    @OptIn(SymbolInternals::class)
    override fun visitFunctionCall(
        functionCall: FirFunctionCall,
        data: Unit,
    ): VisitResult {
        val callArgs = visitCallArguments(functionCall)

        val callee = mhpRequireNotNull(
            functionCall.calleeReference.toResolvedFunctionSymbol(),
            "NO_RESOLVED_CALLEE",
        )

        if (callee is FirConstructorSymbol) {
            return VisitResult.unhandled(AccessTree.seq(callArgs.allArgTrees))
        }

        val trees = getComputedOr(callee) {
            val body = callee.fir.body
            if (body != null) analyzeFunction(callee, body)
            else {
                messageCollector.report(
                    CompilerMessageSeverity.LOGGING, "Function ${callee.callableId} has no body, synthesizing access"
                )
                AccessTreeVariants.pure(callArgs.synthesizedAccess)
            }
        }

        if (trees == null) {
            messageCollector.report(
                CompilerMessageSeverity.LOGGING, "Call to ${callee.callableId} has no tree, skipping"
            )

            return VisitResult.unhandled()
        }

        val tree = trees.pruned

        val parameterSubstitution = getParameterSubstitution(functionCall, callArgs)
        val parametersSubstitutedTree = tree.substituteParameters(parameterSubstitution)

        val loc = functionCall.getSourceLocation()
        val locationTree = parametersSubstitutedTree.prependScopeLocation(loc)

        val calleeTree = AccessTree.meta(locationTree, callArgs.inliningSources)

        val resultTree = AccessTree.seq(callArgs.allArgTrees + listOf(calleeTree))

        return VisitResult.unhandled(resultTree)
    }

    // endregion

    // region Expression overrides

    override fun visitComponentCall(
        componentCall: FirComponentCall,
        data: Unit,
    ): VisitResult {
        val receiverResult = componentCall.explicitReceiver.toExpressionResult()
        return receiverResult.mapValue { ArgumentValue.Unhandled }
    }

    override fun visitThisReceiverExpression(
        thisReceiverExpression: FirThisReceiverExpression,
        data: Unit,
    ): VisitResult {
        val boundSymbol = mhpRequireNotNull(
            thisReceiverExpression.calleeReference.boundSymbol,
            "NO_BOUND_SYMBOL",
        ) { thisReceiverExpression.render() }

        val value = ArgumentValue.fromSymbol(boundSymbol)
            ?: logUnhandled("UNHANDLED_ARGUMENT_VALUE", "this receiver", thisReceiverExpression.render())
        return VisitResult.expression(value)
    }

    override fun visitPropertyAccessExpression(
        propertyAccessExpression: FirPropertyAccessExpression,
        data: Unit,
    ): VisitResult {
        val symbol = mhpRequireNotNull(
            propertyAccessExpression.toResolvedCallableSymbol(),
            "NO_PROPERTY_SYMBOL",
        ) { propertyAccessExpression.render() }

        return when (symbol) {
            is FirPropertySymbol -> {
                val receiver = propertyAccessExpression.dispatchReceiver ?: return run {
                    VisitResult.reference(ValueSymbol.rootProperty(symbol))
                }

                receiver.toExpressionResult().mapValue { value ->
                    when (value) {
                        is ArgumentValue.Unhandled -> value

                        is ArgumentValue.Reference -> {
                            val prop = ValueSymbol.Property(value.symbol, symbol)
                            ArgumentValue.Reference(prop)
                        }

                        else -> logUnhandled(
                            "UNHANDLED_ARGUMENT_VALUE",
                            "property receiver",
                            propertyAccessExpression.render(),
                        )
                    }
                }
            }

            is FirValueParameterSymbol -> VisitResult.reference(ValueSymbol.Value(symbol))
            else -> VisitResult.expression(logUnhandled("UNHANDLED_ARGUMENT_VALUE", "property access", propertyAccessExpression.render()))
        }
    }

    override fun visitResolvedQualifier(
        resolvedQualifier: FirResolvedQualifier,
        data: Unit,
    ): VisitResult {
        val classSymbol = resolvedQualifier.symbol
        val value = if (classSymbol == null) {
            logUnhandled("UNHANDLED_ARGUMENT_VALUE", "resolved qualifier", resolvedQualifier.render())
        } else {
            ArgumentValue.Reference(ValueSymbol.ClassRef(classSymbol))
        }

        return VisitResult.expression(value)
    }

    override fun visitAnonymousFunctionExpression(
        anonymousFunctionExpression: FirAnonymousFunctionExpression,
        data: Unit,
    ): VisitResult {
        val lambda = anonymousFunctionExpression.anonymousFunction
        val lambdaBody = mhpRequireNotNull(lambda.body, "LAMBDA_NO_BODY") {
            lambda.symbol.toString()
        }

        val lambdaLocalProperties = ScopePropertiesCollector.collect(lambdaBody)

        val bodyTree = lambdaBody.toVisitResult().tree

        val args = buildList {
            lambda.receiverParameter?.let {
                add(ValueSymbol.Receiver(it.symbol))
            }
            lambda.valueParameters.forEach {
                add(ValueSymbol.Value(it.symbol))
            }
        }

        val localsSet = lambdaLocalProperties.map {
            ValueSymbol.rootProperty(it)
        }.toSet()
        val localsTree = AccessTree.locals(bodyTree, localsSet)

        return VisitResult.expression(ArgumentValue.Tree(localsTree, args))
    }

    // TODO: handle anonymous object init blocks and property initializers
    override fun visitAnonymousObjectExpression(
        anonymousObjectExpression: FirAnonymousObjectExpression,
        data: Unit,
    ): VisitResult = VisitResult.unhandled()

    override fun visitLiteralExpression(
        literalExpression: FirLiteralExpression,
        data: Unit,
    ): VisitResult = VisitResult.irrelevant()

    override fun visitIntegerLiteralOperatorCall(
        integerLiteralOperatorCall: FirIntegerLiteralOperatorCall,
        data: Unit,
    ): VisitResult = VisitResult.irrelevant()

    override fun visitSafeCallExpression(
        safeCallExpression: FirSafeCallExpression,
        data: Unit,
    ): VisitResult {
        val receiverResult = safeCallExpression.receiver.toVisitResult()
        val selectorResult = safeCallExpression.selector.toVisitResult()
        val tree = AccessTree.seq(receiverResult.tree, selectorResult.tree)

        return VisitResult.unhandled(tree)
    }

    override fun visitElvisExpression(
        elvisExpression: FirElvisExpression,
        data: Unit,
    ): VisitResult {
        val lhsResult = elvisExpression.lhs.toVisitResult()
        val rhsResult = elvisExpression.rhs.toVisitResult()
        val tree = AccessTree.seq(
            lhsResult.tree,
            AccessTree.branch(listOf(lhsResult.tree, rhsResult.tree))
        )

        return VisitResult.unhandled(tree)
    }

    override fun visitTypeOperatorCall(
        typeOperatorCall: FirTypeOperatorCall,
        data: Unit,
    ): VisitResult {
        val argResult = typeOperatorCall.arguments.firstOrNull()?.toExpressionResult()
            ?: return VisitResult.irrelevant()

        return VisitResult.expression(argResult.tree, argResult.value)
    }

    override fun visitBooleanOperatorExpression(
        booleanOperatorExpression: FirBooleanOperatorExpression,
        data: Unit,
    ): VisitResult {
        val lhsResult = booleanOperatorExpression.leftOperand.toVisitResult()
        val rhsResult = booleanOperatorExpression.rightOperand.toVisitResult()
        val tree = AccessTree.seq(lhsResult.tree, rhsResult.tree)

        return VisitResult.irrelevant(tree)
    }

    override fun visitEqualityOperatorCall(
        equalityOperatorCall: FirEqualityOperatorCall,
        data: Unit,
    ): VisitResult {
        val trees = equalityOperatorCall.arguments.map { it.toVisitResult().tree }
        val tree = AccessTree.seq(trees)

        return VisitResult.irrelevant(tree)
    }

    override fun visitComparisonExpression(
        comparisonExpression: FirComparisonExpression,
        data: Unit,
    ): VisitResult {
        return comparisonExpression.compareToCall.toVisitResult().let {
            VisitResult.irrelevant(it.tree)
        }
    }

    override fun visitStringConcatenationCall(
        stringConcatenationCall: FirStringConcatenationCall,
        data: Unit,
    ): VisitResult {
        val trees = stringConcatenationCall.arguments.map { it.toVisitResult().tree }
        val tree = AccessTree.seq(trees)

        return VisitResult.irrelevant(tree)
    }

    @OptIn(SymbolInternals::class)
    override fun visitCallableReferenceAccess(
        callableReferenceAccess: FirCallableReferenceAccess,
        data: Unit,
    ): VisitResult {
        val dispatchResult = callableReferenceAccess.dispatchReceiver?.let {
            it to it.toExpressionResult()
        }
        val extensionResult = callableReferenceAccess.extensionReceiver?.let {
            it to it.toExpressionResult()
        }
        val receiverTrees = listOfNotNull(
            dispatchResult?.second?.tree,
            extensionResult?.second?.tree,
        )
        val receiverTree = AccessTree.seq(receiverTrees)

        val calleeSymbol = callableReferenceAccess.toResolvedCallableSymbol()

        if (calleeSymbol !is FirFunctionSymbol<*> || calleeSymbol is FirConstructorSymbol) {
            return VisitResult.unhandled(receiverTree)
        }

        val dispatchValue = dispatchResult?.second?.value ?: run {
            // ::method inside a class - no explicit receiver means implicit this
            if (callableReferenceAccess.explicitReceiver == null) {
                val classTag = calleeSymbol.containingClassLookupTag()
                val classSymbol = classTag?.toClassLikeSymbol(context.session)
                classSymbol?.let { ArgumentValue.Reference(ValueSymbol.ClassThis(it)) }
            } else null
        }
        val extensionValue = extensionResult?.second?.value

        val trees = getComputedOr(calleeSymbol) {
            val body = calleeSymbol.fir.body
            if (body != null) analyzeFunction(calleeSymbol, body)
            else {
                messageCollector.report(
                    CompilerMessageSeverity.LOGGING,
                    "Callable reference ${calleeSymbol.callableId} has no body, synthesizing access",
                )
                val allValues = buildList {
                    extensionValue?.let { add(it) }
                    dispatchValue?.let { add(it) }
                    calleeSymbol.valueParameterSymbols.forEach {
                        add(ArgumentValue.Reference(ValueSymbol.Value(it)))
                    }
                }
                AccessTreeVariants.pure(AccessTree.access(allValues))
            }
        }

        if (trees == null) {
            messageCollector.report(
                CompilerMessageSeverity.LOGGING,
                "Callable reference to ${calleeSymbol.callableId} has no tree, skipping",
            )
            return VisitResult.unhandled(receiverTree)
        }

        val sub = buildReceiverSubstitution(calleeSymbol, dispatchValue, extensionValue)
        val substitutedTree = trees.pruned.substituteParameters(sub)

        val loc = callableReferenceAccess.getSourceLocation()
        val locationTree = substitutedTree.prependScopeLocation(loc)

        val unboundParams = buildList {
            if (dispatchValue == null) {
                val classTag = calleeSymbol.containingClassLookupTag()
                val classSymbol = classTag?.toClassLikeSymbol(context.session)
                classSymbol?.let { add(ValueSymbol.ClassThis(it)) }
            }
            if (extensionValue == null) {
                calleeSymbol.receiverParameterSymbol?.let {
                    add(ValueSymbol.Receiver(it))
                }
            }
            calleeSymbol.valueParameterSymbols.forEach {
                add(ValueSymbol.Value(it))
            }
        }

        return VisitResult.expression(
            receiverTree,
            ArgumentValue.Tree(locationTree, unboundParams),
        )
    }

    override fun visitGetClassCall(
        getClassCall: FirGetClassCall,
        data: Unit,
    ): VisitResult {
        val argResult = getClassCall.arguments.firstOrNull()?.toVisitResult()

        return VisitResult.irrelevant(argResult?.tree ?: AccessTree.Empty)
    }

    override fun visitIncrementDecrementExpression(
        incrementDecrementExpression: FirIncrementDecrementExpression,
        data: Unit,
    ): VisitResult {
        val operandResult = incrementDecrementExpression.expression.toVisitResult()

        return VisitResult.unhandled(operandResult.tree)
    }

    override fun visitThrowExpression(
        throwExpression: FirThrowExpression,
        data: Unit,
    ): VisitResult {
        val exceptionResult = throwExpression.exception.toVisitResult()

        return VisitResult.irrelevant(exceptionResult.tree)
    }

    override fun visitVarargArgumentsExpression(
        varargArgumentsExpression: FirVarargArgumentsExpression,
        data: Unit,
    ): VisitResult {
        val trees = varargArgumentsExpression.arguments.map { it.toVisitResult().tree }

        return VisitResult.irrelevant(AccessTree.seq(trees))
    }

    override fun visitSamConversionExpression(
        samConversionExpression: FirSamConversionExpression,
        data: Unit,
    ): VisitResult = samConversionExpression.expression.toVisitResult()

    // endregion

    // region Call helpers

    private data class CallArguments(
        private val argResults: List<Pair<FirExpression, ExpressionResult>>,
        private val extensionResult: Pair<FirExpression, ExpressionResult>?,
        private val dispatchResult: Pair<FirExpression, ExpressionResult>?,
    ) {
        val argsMap: Map<FirExpression, ArgumentValue> by lazy {
            argResults.associate { it.first to it.second.value }
        }

        val argValues: List<ArgumentValue> by lazy {
            argResults.map { it.second.value }
        }

        val allArgTrees: List<AccessTree> by lazy {
            buildList {
                extensionResult?.let { add(it.second.tree) }
                dispatchResult?.let { add(it.second.tree) }
                argResults.forEach { add(it.second.tree) }
            }
        }

        val extensionValue: ArgumentValue? by lazy {
            extensionResult?.second?.value
        }

        val dispatchSymbol: ValueSymbol? by lazy {
            (dispatchResult?.second?.value as? ArgumentValue.Reference)?.symbol
        }

        val dispatchValue: ArgumentValue? by lazy {
            dispatchResult?.second?.value
        }

        val inliningSources: Map<ValueSymbol, KtSourceElement> by lazy {
            buildMap {
                fun addSource(argExpr: FirExpression, argValue: ArgumentValue) {
                    if (argValue !is ArgumentValue.Reference) return
                    val source = argExpr.source ?: return
                    put(argValue.symbol, source)
                }

                argResults.forEach { (expr, result) ->
                    addSource(expr, result.value)
                }
                extensionResult?.let { (expr, result) ->
                    addSource(expr, result.value)
                }
                dispatchResult?.let { (expr, result) ->
                    addSource(expr, result.value)
                }
            }
        }

        val synthesizedAccess: AccessTree by lazy {
            val args = buildList {
                extensionResult?.let { add(it.second.value) }
                dispatchResult?.let { add(it.second.value) }
                argResults.forEach { add(it.second.value) }
            }

            AccessTree.access(args)
        }
    }

    private fun visitCallArguments(call: FirFunctionCall): CallArguments {
        val argResults = call.arguments.map {
            it to it.toExpressionResult()
        }
        val extensionResult = call.extensionReceiver?.let {
            it to it.toExpressionResult()
        }
        val dispatchResult = call.dispatchReceiver?.let {
            it to it.toExpressionResult()
        }

        return CallArguments(argResults, extensionResult, dispatchResult)
    }

    private fun getParameterSubstitution(
        call: FirFunctionCall,
        callArgs: CallArguments,
    ): Substitution {
        val callee = mhpRequireNotNull(
            call.calleeReference.toResolvedFunctionSymbol(),
            "NO_RESOLVED_CALLEE",
        )

        val base = buildReceiverSubstitution(callee, callArgs.dispatchValue, callArgs.extensionValue)

        val valueParams = buildMap {
            val mapping = mhpRequireNotNull(
                call.resolvedArgumentMapping,
                "NO_RESOLVED_ARGUMENT_MAPPING"
            )

            mapping.forEach { (arg, param) ->
                val value = callArgs.argsMap[arg] ?: ArgumentValue.Unhandled
                put(param.symbol, value)
            }
        }

        return Substitution(valueParams, base.receiverParams, base.classThisParams)
    }

    private fun buildReceiverSubstitution(
        callee: FirFunctionSymbol<*>,
        dispatchValue: ArgumentValue?,
        extensionValue: ArgumentValue?,
    ): Substitution {
        val receiverParams = buildMap {
            extensionValue?.let {
                val receiverSymbol = mhpRequireNotNull(
                    callee.receiverParameterSymbol,
                    "NO_RECEIVER_PARAMETER",
                ) { callee.callableId.toString() }
                put(receiverSymbol, it)
            }
        }

        val classThisParams = buildMap {
            dispatchValue?.let {
                val classTag = mhpRequireNotNull(
                    callee.containingClassLookupTag(),
                    "NO_CONTAINING_CLASS",
                ) { callee.callableId.toString() }
                val classSymbol = mhpRequireNotNull(
                    classTag.toClassLikeSymbol(context.session),
                    "UNRESOLVED_CLASS_SYMBOL",
                ) { callee.callableId.toString() }
                put(classSymbol, it)
            }
        }

        return Substitution(emptyMap(), receiverParams, classThisParams)
    }

    @OptIn(SymbolInternals::class)
    private fun FirElement.getSourceLocation(): Location {
        val source = mhpRequireNotNull(source, "NO_SOURCE")
        val fileSymbol = mhpRequireNotNull(context.containingFileSymbol, "NO_CONTAINING_FILE")
        val fileName = fileSymbol.sourceFile?.name ?: "<unknown>"
        val linesMapping = fileSymbol.fir.sourceFileLinesMapping
        val (line, column) = linesMapping?.getLineAndColumnByOffset(source.startOffset) ?: (0 to 0)
        return Location.Source(fileName, line + 1, column + 1)
    }

    // endregion

    // region Logging

    private fun logUnhandled(key: String, kind: String, detail: String): ArgumentValue.Unhandled {
        messageCollector.report(
            CompilerMessageSeverity.WARNING,
            "Unhandled $kind: $detail",
        )
        context.session.mhpFindingsCollector.addWarning(
            functionFqName = currentFunctionFqName,
            key = key,
            detail = "$kind: $detail",
        )

        return ArgumentValue.Unhandled
    }

    // endregion

    // region Interprocedural analysis

    private fun analyzeFunction(
        symbol: FirFunctionSymbol<*>,
        body: FirBlock,
    ): AccessTreeVariants? {
        val storage = context.session.mhpAccessTreeStorage
        val previousFqName = currentFunctionFqName
        currentFunctionFqName = symbol.callableId.toString()
        try {
            return storage.computing(symbol) {
                body.toVisitResult().tree
            }
        } finally {
            currentFunctionFqName = previousFqName
        }
    }

    fun getAccessTree(
        symbol: FirFunctionSymbol<*>, body: FirBlock
    ): AccessTree? = getComputedOr(symbol) {
        analyzeFunction(symbol, body)
    }?.full

    private fun getComputedOr(
        symbol: FirFunctionSymbol<*>,
        otherwise: () -> AccessTreeVariants?,
    ): AccessTreeVariants? {
        val storage = context.session.mhpAccessTreeStorage

        return when (val result = storage.get(symbol)) {
            is AccessTreeResult.Found -> result.trees
            is AccessTreeResult.Failed -> throw result.exception
            is AccessTreeResult.NotFound -> otherwise()
        }
    }

    // endregion
}
