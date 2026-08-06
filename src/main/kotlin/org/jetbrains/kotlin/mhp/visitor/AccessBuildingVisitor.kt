package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirAnonymousObjectExpression
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirBooleanOperatorExpression
import org.jetbrains.kotlin.fir.expressions.FirCallableReferenceAccess
import org.jetbrains.kotlin.fir.expressions.FirCheckNotNullCall
import org.jetbrains.kotlin.fir.expressions.FirCheckedSafeCallSubject
import org.jetbrains.kotlin.fir.expressions.FirComparisonExpression
import org.jetbrains.kotlin.fir.expressions.FirComponentCall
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
import org.jetbrains.kotlin.fir.expressions.FirWhenSubjectExpression
import org.jetbrains.kotlin.fir.expressions.FirWhileLoop
import org.jetbrains.kotlin.fir.expressions.argument
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.impl.FirElseIfTrueCondition
import org.jetbrains.kotlin.fir.expressions.impl.FirUnitExpression
import org.jetbrains.kotlin.fir.expressions.resolvedArgumentMapping
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.render
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.providers.getContainingFile
import org.jetbrains.kotlin.fir.resolve.toClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirAnonymousFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor
import org.jetbrains.kotlin.mhp.analysis.isDynamicCoroutineContext
import org.jetbrains.kotlin.mhp.mhpRequireNotNull
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.services.FunctionInfo
import org.jetbrains.kotlin.mhp.services.MhpFunctionInfoStorage.FunctionInfoResult
import org.jetbrains.kotlin.mhp.services.mhpFindingsCollector
import org.jetbrains.kotlin.mhp.services.mhpFunctionInfoStorage
import org.jetbrains.kotlin.mhp.visitor.VisitResult.ExpressionResult
import org.jetbrains.kotlin.mhp.models.buildArgumentMapping as buildCallArgumentMapping

class AccessBuildingVisitor(
    private val context: CheckerContext,
    private val messageCollector: MessageCollector,
) : FirVisitor<VisitResult, AccessType?>() {
    @OptIn(SymbolInternals::class)
    private var currentFile: FirFile = mhpRequireNotNull(
        context.containingFileSymbol?.fir,
        "NO_FILE_SYMBOL",
    )

    private fun FirElement.toVisitResult(accessType: AccessType? = null): VisitResult =
        accept(this@AccessBuildingVisitor, accessType)

    private fun FirElement.toAccessTree(): AccessTree = toVisitResult(AccessType.READ).tree

    private fun FirExpression.toExpressionResult(accessType: AccessType? = null): ExpressionResult {
        val res = accept(this@AccessBuildingVisitor, accessType)
        return res as ExpressionResult
    }

    // region Fallback

    override fun visitElement(
        element: FirElement,
        data: AccessType?,
    ): VisitResult {
        when (element) {
            is FirElseIfTrueCondition -> return VisitResult.irrelevant()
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
        data: AccessType?,
    ): VisitResult = smartCastExpression.originalExpression.toVisitResult(data)

    override fun visitCheckedSafeCallSubject(
        checkedSafeCallSubject: FirCheckedSafeCallSubject,
        data: AccessType?,
    ): VisitResult = checkedSafeCallSubject.originalReceiverRef.value.toVisitResult(data)

    override fun visitCheckNotNullCall(
        checkNotNullCall: FirCheckNotNullCall,
        data: AccessType?,
    ): VisitResult = checkNotNullCall.argument.toVisitResult(data)

    override fun visitDesugaredAssignmentValueReferenceExpression(
        desugaredAssignmentValueReferenceExpression: FirDesugaredAssignmentValueReferenceExpression,
        data: AccessType?,
    ): VisitResult = desugaredAssignmentValueReferenceExpression.expressionRef.value.toVisitResult(data)

    override fun visitSpreadArgumentExpression(
        spreadArgumentExpression: FirSpreadArgumentExpression,
        data: AccessType?,
    ): VisitResult = spreadArgumentExpression.expression.toVisitResult(data)

    // endregion

    // region Statement-level overrides

    override fun visitBlock(
        block: FirBlock,
        data: AccessType?,
    ): VisitResult {
        val children = block.statements.map { it.toVisitResult(AccessType.READ).tree }
        val localProperties = ScopePropertiesCollector.collect(block)
        val tree = AccessTree.firLocals(AccessTree.seq(children), localProperties)

        return VisitResult.unhandled(tree)
    }

    override fun visitWhileLoop(
        whileLoop: FirWhileLoop,
        data: AccessType?,
    ): VisitResult = visitLoopImpl(whileLoop)

    override fun visitDoWhileLoop(
        doWhileLoop: FirDoWhileLoop,
        data: AccessType?,
    ): VisitResult = visitLoopImpl(doWhileLoop)

    private fun visitLoopImpl(loop: FirLoop): VisitResult {
        val condition = loop.condition.toVisitResult(AccessType.READ).tree
        val block = loop.block.toVisitResult(AccessType.READ).tree

        val iteration = if (loop is FirDoWhileLoop) {
            AccessTree.seq(block, condition)
        } else {
            AccessTree.seq(condition, block)
        }

        return VisitResult.statement(AccessTree.repeat(iteration))
    }

    override fun visitWhenExpression(
        whenExpression: FirWhenExpression,
        data: AccessType?,
    ): VisitResult {
        val subjectVariable = whenExpression.subjectVariable
        val subject = subjectVariable
            ?.toVisitResult(AccessType.READ)
            ?.tree
            ?: AccessTree.Empty
        val branches = whenExpression.branches.foldRight(AccessTree.empty) { it, acc ->
            val condition = it.condition.toVisitResult(AccessType.READ).tree
            val branch = it.result.toVisitResult(AccessType.READ).tree

            AccessTree.seq(
                condition,
                AccessTree.branch(branch, acc)
            )
        }
        val tree = AccessTree.seq(subject, branches)
        val subjectProperties = (subjectVariable as? FirProperty)
            ?.takeIf { it.isTrackableLocal }
            ?.let { setOf(it.symbol) }
            ?: emptySet()

        return VisitResult.unhandled(AccessTree.firLocals(tree, subjectProperties))
    }

    override fun visitWhenSubjectExpression(
        whenSubjectExpression: FirWhenSubjectExpression,
        data: AccessType?,
    ): VisitResult = VisitResult.irrelevant()

    override fun visitReturnExpression(
        returnExpression: FirReturnExpression,
        data: AccessType?,
    ): VisitResult = returnExpression.result.toVisitResult(AccessType.READ)

    // TODO: model try/catch as branch instead of seq
    override fun visitTryExpression(
        tryExpression: FirTryExpression,
        data: AccessType?,
    ): VisitResult {
        val trees = buildList {
            add(tryExpression.tryBlock.toVisitResult(AccessType.READ).tree)
            tryExpression.catches.forEach {
                add(it.block.toVisitResult(AccessType.READ).tree)
            }
            tryExpression.finallyBlock?.let {
                add(it.toVisitResult(AccessType.READ).tree)
            }
        }

        return VisitResult.unhandled(AccessTree.seq(trees))
    }

    override fun visitProperty(
        property: FirProperty,
        data: AccessType?,
    ): VisitResult {
        val initializer = property.initializer ?: return VisitResult.empty
        return VisitResult.statement(initializer.toVisitResult(AccessType.READ).tree)
    }

    override fun visitVariableAssignment(
        variableAssignment: FirVariableAssignment,
        data: AccessType?,
    ): VisitResult {
        val lValueResult = variableAssignment.lValue.toExpressionResult()
        val rValueResult = variableAssignment.rValue.toVisitResult(AccessType.READ)
        val writeTree = lValueResult.value.makeAccess(
            variableAssignment,
            AccessType.WRITE,
        )
        val tree = AccessTree.seq(lValueResult.tree, rValueResult.tree, writeTree)
        return VisitResult.statement(tree)
    }

    // endregion

    // region Call overrides

    override fun visitImplicitInvokeCall(
        implicitInvokeCall: FirImplicitInvokeCall,
        data: AccessType?,
    ): VisitResult {
        val callArgs = visitCallArguments(implicitInvokeCall)
        val child = callArgs.dispatchSymbol?.let {
            AccessTree.invoke(it, callArgs.argValues)
        } ?: AccessTree.access(callArgs.argValues, AccessType.UNKNOWN)
        val rawSource = mhpRequireNotNull(implicitInvokeCall.source, "NO_SOURCE")
        val meta = AccessTree.sources(child, callArgs.inliningSources, ResolvedSource(rawSource, currentFile))
        val result = AccessTree.seq(callArgs.allArgTrees + listOf(meta))

        return VisitResult.unhandled(result)
    }

    override fun visitFunctionCall(
        functionCall: FirFunctionCall,
        data: AccessType?,
    ): VisitResult {
        val callArgs = visitCallArguments(functionCall)

        val callee = mhpRequireNotNull(
            functionCall.calleeReference.toResolvedFunctionSymbol(),
            "NO_RESOLVED_CALLEE",
        )

        val resultTree = if (callee is FirConstructorSymbol) {
            AccessTree.seq(callArgs.allArgTrees)
        } else {
            val arguments = buildArgumentMapping(functionCall, callArgs)
            val callTree = AccessTree.call(callee, arguments, functionCall.getSourceLocation())
            val source = mhpRequireNotNull(functionCall.source, "NO_SOURCE")
            val callSource = ResolvedSource(source, currentFile)
            val calleeTree = AccessTree.sources(callTree, callArgs.inliningSources, callSource)
            AccessTree.seq(callArgs.allArgTrees + listOf(calleeTree))
        }

        return if (functionCall.isDynamicCoroutineContext(context.session)) {
            val loc = functionCall.getSourceLocation()
            val context = CoroutineContext.Dynamic(functionCall, loc)

            VisitResult.expression(resultTree, ArgumentValue.Context(context))
        } else {
            VisitResult.unhandled(resultTree)
        }
    }

    // endregion

    // region Expression overrides

    override fun visitComponentCall(
        componentCall: FirComponentCall,
        data: AccessType?,
    ): VisitResult {
        val receiverResult = componentCall.explicitReceiver.toExpressionResult(AccessType.READ)
        return receiverResult.mapValue { ArgumentValue.Unhandled }
    }

    override fun visitThisReceiverExpression(
        thisReceiverExpression: FirThisReceiverExpression,
        data: AccessType?,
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
        data: AccessType?,
    ): ExpressionResult {
        val result = propertyAccessExpression.toExpressionResult()

        if (data == null) return result

        val access = result.value.makeAccess(propertyAccessExpression, data)
        val tree = AccessTree.seq(result.tree, access)

        return VisitResult.expression(tree, result.value)
    }

    private fun FirPropertyAccessExpression.toExpressionResult(): ExpressionResult {
        val symbol = mhpRequireNotNull(
            toResolvedCallableSymbol(),
            "NO_PROPERTY_SYMBOL",
        ) { render() }

        return when (symbol) {
            is FirPropertySymbol -> {
                val receiver = dispatchReceiver ?: return VisitResult.reference(ValueSymbol.rootProperty(symbol))

                receiver.toExpressionResult(AccessType.READ).mapValue { value ->
                    when (value) {
                        is ArgumentValue.Unhandled -> value

                        is ArgumentValue.Reference -> {
                            val prop = ValueSymbol.Property(value.symbol, symbol)
                            ArgumentValue.Reference(prop)
                        }

                        else -> logUnhandled(
                            "UNHANDLED_ARGUMENT_VALUE",
                            "property receiver",
                            render(),
                        )
                    }
                }
            }

            is FirValueParameterSymbol ->
                VisitResult.reference(ValueSymbol.Value(symbol))

            else -> VisitResult.expression(
                logUnhandled(
                    "UNHANDLED_ARGUMENT_VALUE",
                    "property access",
                    render(),
                ),
            )
        }
    }

    override fun visitResolvedQualifier(
        resolvedQualifier: FirResolvedQualifier,
        data: AccessType?,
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
        data: AccessType?,
    ): VisitResult {
        val lambda = anonymousFunctionExpression.anonymousFunction
        val lambdaBody = mhpRequireNotNull(lambda.body, "LAMBDA_NO_BODY") {
            lambda.symbol.toString()
        }

        val info = getFunctionInfo(lambda.symbol, lambdaBody)

        val parameters = buildList {
            lambda.receiverParameter?.let {
                add(ValueSymbol.Receiver(it.symbol))
            }
            lambda.valueParameters.forEach {
                add(ValueSymbol.Value(it.symbol))
            }
        }

        val value = ArgumentValue.Tree(info.pruned, parameters)

        return VisitResult.expression(value)
    }

    // TODO: handle anonymous object init blocks and property initializers
    override fun visitAnonymousObjectExpression(
        anonymousObjectExpression: FirAnonymousObjectExpression,
        data: AccessType?,
    ): VisitResult = VisitResult.unhandled()

    override fun visitLiteralExpression(
        literalExpression: FirLiteralExpression,
        data: AccessType?,
    ): VisitResult = VisitResult.irrelevant()

    override fun visitIntegerLiteralOperatorCall(
        integerLiteralOperatorCall: FirIntegerLiteralOperatorCall,
        data: AccessType?,
    ): VisitResult = VisitResult.irrelevant()

    override fun visitSafeCallExpression(
        safeCallExpression: FirSafeCallExpression,
        data: AccessType?,
    ): VisitResult {
        val receiverResult = safeCallExpression.receiver.toVisitResult(AccessType.READ)
        val selectorResult = safeCallExpression.selector.toVisitResult(AccessType.READ)
        val tree = AccessTree.seq(receiverResult.tree, selectorResult.tree)

        return VisitResult.unhandled(tree)
    }

    override fun visitElvisExpression(
        elvisExpression: FirElvisExpression,
        data: AccessType?,
    ): VisitResult {
        val lhsResult = elvisExpression.lhs.toVisitResult(AccessType.READ)
        val rhsResult = elvisExpression.rhs.toVisitResult(AccessType.READ)
        val tree = AccessTree.seq(lhsResult.tree, rhsResult.tree)

        return VisitResult.unhandled(tree)
    }

    override fun visitTypeOperatorCall(
        typeOperatorCall: FirTypeOperatorCall,
        data: AccessType?,
    ): VisitResult {
        val argResult = typeOperatorCall.arguments.firstOrNull()?.toExpressionResult(data)
            ?: return VisitResult.irrelevant()

        return VisitResult.expression(argResult.tree, argResult.value)
    }

    override fun visitBooleanOperatorExpression(
        booleanOperatorExpression: FirBooleanOperatorExpression,
        data: AccessType?,
    ): VisitResult {
        val lhsResult = booleanOperatorExpression.leftOperand.toVisitResult(AccessType.READ)
        val rhsResult = booleanOperatorExpression.rightOperand.toVisitResult(AccessType.READ)
        val tree = AccessTree.seq(lhsResult.tree, rhsResult.tree)

        return VisitResult.irrelevant(tree)
    }

    override fun visitEqualityOperatorCall(
        equalityOperatorCall: FirEqualityOperatorCall,
        data: AccessType?,
    ): VisitResult {
        val trees = equalityOperatorCall.arguments.map { it.toVisitResult(AccessType.READ).tree }
        val tree = AccessTree.seq(trees)

        return VisitResult.irrelevant(tree)
    }

    override fun visitComparisonExpression(
        comparisonExpression: FirComparisonExpression,
        data: AccessType?,
    ): VisitResult =
        comparisonExpression.compareToCall.toVisitResult(AccessType.READ).let {
            VisitResult.irrelevant(it.tree)
        }

    override fun visitStringConcatenationCall(
        stringConcatenationCall: FirStringConcatenationCall,
        data: AccessType?,
    ): VisitResult {
        val trees = stringConcatenationCall.arguments.map { it.toVisitResult(AccessType.READ).tree }
        val tree = AccessTree.seq(trees)

        return VisitResult.irrelevant(tree)
    }

    override fun visitCallableReferenceAccess(
        callableReferenceAccess: FirCallableReferenceAccess,
        data: AccessType?,
    ): VisitResult {
        val dispatchResult = callableReferenceAccess.dispatchReceiver?.toExpressionResult(AccessType.READ)
        val extensionResult = callableReferenceAccess.extensionReceiver?.toExpressionResult(AccessType.READ)
        val receiverTrees = listOfNotNull(
            dispatchResult?.tree,
            extensionResult?.tree,
        )
        val receiverTree = AccessTree.seq(receiverTrees)

        val calleeSymbol = callableReferenceAccess.toResolvedCallableSymbol()
        if (calleeSymbol !is FirFunctionSymbol<*> || calleeSymbol is FirConstructorSymbol) {
            return VisitResult.unhandled(receiverTree)
        }

        val dispatchValue = dispatchResult?.value ?: run {
            // ::method inside a class - no explicit receiver means implicit this
            if (callableReferenceAccess.explicitReceiver == null) {
                val classTag = calleeSymbol.containingClassLookupTag()
                val classSymbol = classTag?.toClassLikeSymbol(context.session)
                classSymbol?.let { ArgumentValue.Reference(ValueSymbol.ClassThis(it)) }
            } else {
                null
            }
        }
        val extensionValue = extensionResult?.value

        val arguments = buildReceiverArguments(calleeSymbol, dispatchValue, extensionValue)
        val callTree = AccessTree.call(calleeSymbol, arguments, callableReferenceAccess.getSourceLocation())
        val source = mhpRequireNotNull(callableReferenceAccess.source, "NO_SOURCE")
        val callSource = ResolvedSource(source, currentFile)
        val locationTree = AccessTree.sources(callTree, emptyMap(), callSource)

        val parameters = buildList {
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
            ArgumentValue.Tree(locationTree, parameters),
        )
    }

    override fun visitGetClassCall(
        getClassCall: FirGetClassCall,
        data: AccessType?,
    ): VisitResult {
        val argResult = getClassCall.arguments.firstOrNull()?.toVisitResult(AccessType.READ)

        return VisitResult.irrelevant(argResult?.tree ?: AccessTree.Empty)
    }

    override fun visitIncrementDecrementExpression(
        incrementDecrementExpression: FirIncrementDecrementExpression,
        data: AccessType?,
    ): VisitResult {
        val operandResult = incrementDecrementExpression.expression.toExpressionResult(AccessType.READ)
        val writeTree = operandResult.value.makeAccess(
            incrementDecrementExpression,
            AccessType.WRITE,
        )

        return VisitResult.unhandled(AccessTree.seq(operandResult.tree, writeTree))
    }

    override fun visitThrowExpression(
        throwExpression: FirThrowExpression,
        data: AccessType?,
    ): VisitResult {
        val exceptionResult = throwExpression.exception.toVisitResult(AccessType.READ)

        return VisitResult.irrelevant(exceptionResult.tree)
    }

    override fun visitVarargArgumentsExpression(
        varargArgumentsExpression: FirVarargArgumentsExpression,
        data: AccessType?,
    ): VisitResult {
        val trees = varargArgumentsExpression.arguments.map { it.toVisitResult(data).tree }

        return VisitResult.unhandled(AccessTree.seq(trees))
    }

    override fun visitSamConversionExpression(
        samConversionExpression: FirSamConversionExpression,
        data: AccessType?,
    ): VisitResult = samConversionExpression.expression.toVisitResult(data)

    // endregion

    // region Call helpers

    private data class CallArguments(
        private val argResults: List<Pair<FirExpression, ExpressionResult>>,
        private val extensionResult: Pair<FirExpression, ExpressionResult>?,
        private val dispatchResult: Pair<FirExpression, ExpressionResult>?,
        private val callerFile: FirFile,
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

        val inliningSources: Map<ValueSymbol, ResolvedSource> by lazy {
            buildMap {
                fun addSource(
                    argExpr: FirExpression,
                    argValue: ArgumentValue,
                ) {
                    if (argValue !is ArgumentValue.Reference) return
                    val source = argExpr.source ?: return
                    put(argValue.symbol, ResolvedSource(source, callerFile))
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

        return CallArguments(argResults, extensionResult, dispatchResult, currentFile)
    }

    private fun ArgumentValue.makeAccess(
        element: FirElement,
        type: AccessType,
    ): AccessTree {
        val reference = this as? ArgumentValue.Reference ?: return AccessTree.Empty
        val elementSource = mhpRequireNotNull(element.source, "NO_SOURCE")
        val source = ResolvedSource(elementSource, currentFile)
        val sources = mapOf(reference.symbol to source)
        val access = AccessTree.access(listOf(reference), type)
        return AccessTree.sources(access, sources, source)
    }

    private fun buildArgumentMapping(
        call: FirFunctionCall,
        callArgs: CallArguments,
    ): CallArgumentMapping {
        val callee = mhpRequireNotNull(
            call.calleeReference.toResolvedFunctionSymbol(),
            "NO_RESOLVED_CALLEE",
        )

        val mapping = mhpRequireNotNull(
            call.resolvedArgumentMapping,
            "NO_RESOLVED_ARGUMENT_MAPPING",
        )

        return buildCallArgumentMapping {
            buildReceiverArgumentsImpl(callee, callArgs.dispatchValue, callArgs.extensionValue)
            mapping.forEach { (arg, param) ->
                val value = callArgs.argsMap[arg] ?: ArgumentValue.Unhandled
                put(param.symbol, value)
            }
        }
    }

    private fun buildReceiverArguments(
        callee: FirFunctionSymbol<*>,
        dispatchValue: ArgumentValue?,
        extensionValue: ArgumentValue?,
    ): CallArgumentMapping =
        buildCallArgumentMapping {
            buildReceiverArgumentsImpl(callee, dispatchValue, extensionValue)
        }

    private fun CallArgumentMapping.Builder.buildReceiverArgumentsImpl(
        callee: FirFunctionSymbol<*>,
        dispatchValue: ArgumentValue?,
        extensionValue: ArgumentValue?,
    ) {
        extensionValue?.let {
            val receiverSymbol = mhpRequireNotNull(
                callee.receiverParameterSymbol,
                "NO_RECEIVER_PARAMETER",
            ) { callee.callableId.toString() }
            put(receiverSymbol, it)
        }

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

    private fun FirElement.getSourceLocation(): Location {
        val source = mhpRequireNotNull(source, "NO_SOURCE")
        return Location.Source(source)
    }

    // endregion

    // region Logging

    private fun logUnhandled(
        key: String,
        kind: String,
        detail: String,
    ): ArgumentValue.Unhandled {
        messageCollector.report(
            CompilerMessageSeverity.WARNING,
            "Unhandled $kind: $detail",
        )
        context.session.mhpFindingsCollector.addWarning(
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
    ): FunctionInfo {
        val savedFile = currentFile
        return try {
            if (!isSameFile(symbol)) {
                val symbolFile = symbol.moduleData.session.firProvider
                    .getContainingFile(symbol)
                currentFile =
                    mhpRequireNotNull(symbolFile, "NO_FILE") {
                        "No file for ${symbol.callableId}"
                    }
            }

            context.session.mhpFunctionInfoStorage.compute(symbol) {
                val tree = body.toAccessTree()
                FunctionInfo.from(tree)
            }
        } finally {
            currentFile = savedFile
        }
    }

    private fun isSameFile(symbol: FirFunctionSymbol<*>): Boolean =
        symbol is FirAnonymousFunctionSymbol || symbol.callableId.isLocal

    fun getAccessTree(
        symbol: FirFunctionSymbol<*>,
        body: FirBlock,
    ): AccessTree = getFunctionInfo(symbol, body).tree

    @OptIn(SymbolInternals::class)
    fun getAccessTree(symbol: FirFunctionSymbol<*>): AccessTree? {
        val info = getAvailableFunctionInfo(symbol)
            ?: symbol.fir.body?.let { analyzeFunction(symbol, it) }
            ?: return null

        return info.pruned
    }

    private fun getFunctionInfo(
        symbol: FirFunctionSymbol<*>,
        body: FirBlock,
    ): FunctionInfo = getAvailableFunctionInfo(symbol) ?: analyzeFunction(symbol, body)

    private fun getAvailableFunctionInfo(symbol: FirFunctionSymbol<*>): FunctionInfo? {
        val storage = context.session.mhpFunctionInfoStorage

        return when (val result = storage.get(symbol)) {
            is FunctionInfoResult.Found -> result.info
            is FunctionInfoResult.Failed -> throw result.exception
            is FunctionInfoResult.NotFound -> null
        }
    }

    // endregion
}
