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
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirBooleanOperatorExpression
import org.jetbrains.kotlin.fir.expressions.FirCall
import org.jetbrains.kotlin.fir.expressions.FirCallableReferenceAccess
import org.jetbrains.kotlin.fir.expressions.FirComparisonExpression
import org.jetbrains.kotlin.fir.expressions.FirElvisExpression
import org.jetbrains.kotlin.fir.expressions.FirEqualityOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirGetClassCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirIncrementDecrementExpression
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirResolvedQualifier
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirSafeCallExpression
import org.jetbrains.kotlin.fir.expressions.FirSamConversionExpression
import org.jetbrains.kotlin.fir.expressions.FirStringConcatenationCall
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.expressions.FirThrowExpression
import org.jetbrains.kotlin.fir.expressions.FirTryExpression
import org.jetbrains.kotlin.fir.expressions.FirTypeOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirVariableAssignment
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.resolvedArgumentMapping
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.expressions.unwrapExpression
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.render
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.resolve.toClassSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.declarations.FirProperty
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

    override fun visitElement(
        element: FirElement,
        data: Unit,
    ): VisitResult = when (element) {
        is FirBlock -> visitBlockImpl(element)
        is FirLoop -> visitLoopImpl(element)
        is FirWhenExpression -> visitWhenExpressionImpl(element)
        is FirCall -> visitCallImpl(element)
        is FirReturnExpression -> element.result.toVisitResult()
        // TODO: model try/catch as branch instead of seq
        is FirTryExpression -> {
            val trees = buildList {
                add(element.tryBlock.toVisitResult().tree)
                element.catches.forEach {
                    add(it.block.toVisitResult().tree)
                }
                element.finallyBlock?.let {
                    add(it.toVisitResult().tree)
                }
            }
            VisitResult.tree(AccessTree.seq(trees))
        }
        is FirProperty -> {
            val initializer = element.initializer ?: return VisitResult.empty
            VisitResult.tree(initializer.toVisitResult().tree)
        }
        is FirVariableAssignment -> VisitResult.tree(element.rValue.toVisitResult().tree)
        is FirExpression -> visitExpressionImpl(element)
        else -> VisitResult.empty
    }

    private fun visitBlockImpl(block: FirBlock): VisitResult {
        val children = block.statements.map { it.toVisitResult().tree }

        return VisitResult.tree(AccessTree.seq(children))
    }

    private fun visitLoopImpl(loop: FirLoop): VisitResult {
        val block = loop.block.toVisitResult().tree

        val loopLocalProperties = ScopePropertiesCollector.collect(loop.block)
        val localsSet = loopLocalProperties.map { ValueSymbol.rootProperty(it) }.toSet()
        val localsTree = AccessTree.locals(block, localsSet)

        return VisitResult.tree(AccessTree.repeat(localsTree))
    }

    private fun visitWhenExpressionImpl(
        whenExpression: FirWhenExpression,
    ): VisitResult {
        val branches = whenExpression.branches.map {
            val branchTree = it.result.toVisitResult().tree

            val branchLocalProperties = ScopePropertiesCollector.collect(it.result)
            val localsSet = branchLocalProperties.map { prop -> ValueSymbol.rootProperty(prop) }.toSet()
            AccessTree.locals(branchTree, localsSet)
        }

        return VisitResult.tree(AccessTree.branch(branches))
    }

    @OptIn(SymbolInternals::class)
    private fun visitCallImpl(call: FirCall): VisitResult {
        if (call !is FirFunctionCall) return VisitResult.empty

        // 1. Visit ALL sub-expressions once upfront
        val argResults: List<Pair<FirExpression, VisitResult>> = call.arguments.map { it to it.toVisitResult() }
        val extensionResult: VisitResult? = call.extensionReceiver?.toVisitResult()
        val dispatchResult: VisitResult? = call.dispatchReceiver?.toVisitResult()

        // 2. Collect side-effect trees (Kotlin left-to-right evaluation order)
        val argTrees: List<AccessTree> = buildList {
            dispatchResult?.let { add(it.tree) }
            extensionResult?.let { add(it.tree) }
            argResults.forEach { add(it.second.tree) }
        }

        if (call is FirImplicitInvokeCall) {
            val argValues = argResults.map {
                requireNotNull(it.second.value) { "Argument must produce a value" }
            }

            val dispatchSymbol = (dispatchResult?.value as? ArgumentValue.Reference)?.symbol
            val sources = buildInliningSources(call, argResults, extensionResult, dispatchResult)

            val invokeTree = if (dispatchSymbol != null) {
                val invoke = AccessTree.invoke(dispatchSymbol, argValues)
                AccessTree.meta(invoke, sources)
            } else {
                AccessTree.meta(AccessTree.access(argValues), sources)
            }

            val resultTree = AccessTree.seq(argTrees + listOf(invokeTree))
            return VisitResult(resultTree, ArgumentValue.Unhandled)
        }

        val callee = mhpRequireNotNull(
            call.calleeReference.toResolvedFunctionSymbol(),
            "NO_RESOLVED_CALLEE",
        )

        val trees = getComputedOr(callee) {
            val body = callee.fir.body
            if (body != null) analyzeFunction(callee, body)
            else {
                messageCollector.report(
                    CompilerMessageSeverity.LOGGING, "Function ${callee.callableId} has no body, synthesizing access"
                )
                AccessTreeVariants.pure(synthesizeAccess(argResults, extensionResult, dispatchResult))
            }
        }

        if (trees == null) {
            messageCollector.report(
                CompilerMessageSeverity.LOGGING, "Call to ${callee.callableId} has no tree, skipping"
            )

            return VisitResult.empty
        }

        val tree = trees.pruned

        val parameterSubstitution = getParameterSubstitution(call, argResults, extensionResult, dispatchResult)
        val parametersSubstitutedTree = tree.substituteParameters(parameterSubstitution)

        val loc = call.getCallSiteLocation()
        val locationTree = parametersSubstitutedTree.prependScopeLocation(loc)

        val sources = buildInliningSources(call, argResults, extensionResult, dispatchResult)
        val calleeTree = AccessTree.meta(locationTree, sources)

        val resultTree = AccessTree.seq(argTrees + listOf(calleeTree))

        return VisitResult(resultTree, ArgumentValue.Unhandled)
    }

    private fun buildInliningSources(
        call: FirFunctionCall,
        argResults: List<Pair<FirExpression, VisitResult>>,
        extensionResult: VisitResult?,
        dispatchResult: VisitResult?,
    ): Map<ValueSymbol, KtSourceElement> = buildMap {
        fun addSource(argExpr: FirExpression, result: VisitResult) {
            val argValue = result.value
            if (argValue !is ArgumentValue.Reference) return
            val source = argExpr.source ?: return
            put(argValue.symbol, source)
        }

        argResults.forEach { (expr, result) -> addSource(expr, result) }
        call.extensionReceiver?.let { expr ->
            extensionResult?.let { result -> addSource(expr, result) }
        }
        call.dispatchReceiver?.let { expr ->
            dispatchResult?.let { result -> addSource(expr, result) }
        }
    }

    private fun synthesizeAccess(
        argResults: List<Pair<FirExpression, VisitResult>>,
        extensionResult: VisitResult?,
        dispatchResult: VisitResult?,
    ): AccessTree {
        val args = buildList {
            extensionResult?.value?.let { add(it) }
            dispatchResult?.value?.let { add(it) }
            argResults.forEach { it.second.value?.let { v -> add(v) } }
        }

        return AccessTree.access(args)
    }

    private fun getParameterSubstitution(
        call: FirFunctionCall,
        argResults: List<Pair<FirExpression, VisitResult>>,
        extensionResult: VisitResult?,
        dispatchResult: VisitResult?,
    ): Substitution {
        val callee = mhpRequireNotNull(
            call.calleeReference.toResolvedFunctionSymbol(),
            "NO_RESOLVED_CALLEE",
        )

        val argResultMap = argResults.toMap()

        val valueParams = buildMap {
            val mapping = mhpRequireNotNull(call.resolvedArgumentMapping, "NO_RESOLVED_ARGUMENT_MAPPING")

            mapping.forEach { (arg, param) ->
                val result = argResultMap[arg]
                val value = result?.value ?: ArgumentValue.Unhandled
                put(param.symbol, value)
            }
        }

        val receiverParams = buildMap {
            extensionResult?.let { result ->
                val receiverSymbol = mhpRequireNotNull(
                    callee.receiverParameterSymbol,
                    "NO_RECEIVER_PARAMETER",
                ) { callee.callableId.toString() }
                put(receiverSymbol, result.value ?: ArgumentValue.Unhandled)
            }
        }

        val classThisParams = buildMap<FirClassLikeSymbol<*>, ArgumentValue> {
            dispatchResult?.let { result ->
                val classTag = mhpRequireNotNull(
                    callee.containingClassLookupTag(),
                    "NO_CONTAINING_CLASS",
                ) { callee.callableId.toString() }
                val classSymbol = mhpRequireNotNull(
                    classTag.toClassSymbol(context.session),
                    "UNRESOLVED_CLASS_SYMBOL",
                ) { callee.callableId.toString() }
                put(classSymbol, result.value ?: ArgumentValue.Unhandled)
            }
        }

        return Substitution(valueParams, receiverParams, classThisParams)
    }

    @OptIn(SymbolInternals::class)
    private fun FirFunctionCall.getCallSiteLocation(): Location {
        val source = mhpRequireNotNull(source, "CALL_NO_SOURCE")
        val fileSymbol = mhpRequireNotNull(context.containingFileSymbol, "NO_CONTAINING_FILE")
        val fileName = fileSymbol.sourceFile?.name ?: "<unknown>"
        val linesMapping = fileSymbol.fir.sourceFileLinesMapping
        val (line, column) = linesMapping?.getLineAndColumnByOffset(source.startOffset) ?: (0 to 0)
        return Location.Source(fileName, line + 1, column + 1)
    }

    private fun visitExpressionImpl(expression: FirExpression): VisitResult =
        when (val unwrapped = expression.unwrapExpression()) {
            is FirThisReceiverExpression -> {
                val boundSymbol = mhpRequireNotNull(
                    unwrapped.calleeReference.boundSymbol,
                    "NO_BOUND_SYMBOL",
                ) { expression.render() }

                val value = ArgumentValue.fromSymbol(boundSymbol)
                    ?: logUnhandled("this receiver", expression.render())
                VisitResult.value(value)
            }

            is FirPropertyAccessExpression -> {
                val symbol = mhpRequireNotNull(
                    unwrapped.toResolvedCallableSymbol(),
                    "NO_PROPERTY_SYMBOL",
                ) { expression.render() }
                when (symbol) {
                    is FirPropertySymbol -> {
                        val receiver = unwrapped.dispatchReceiver
                        if (receiver == null) {
                            VisitResult.value(ArgumentValue.Reference(ValueSymbol.rootProperty(symbol)))
                        } else {
                            val receiverResult = receiver.toVisitResult()
                            val receiverValue = receiverResult.value ?: ArgumentValue.Unhandled
                            if (receiverValue is ArgumentValue.Unhandled) {
                                VisitResult(receiverResult.tree, ArgumentValue.Unhandled)
                            } else {
                                val root = (receiverValue as? ArgumentValue.Reference)?.symbol
                                if (root == null) {
                                    VisitResult(receiverResult.tree, logUnhandled("property receiver", expression.render()))
                                } else {
                                    val prop = ValueSymbol.Property(root, symbol)
                                    VisitResult(receiverResult.tree, ArgumentValue.Reference(prop))
                                }
                            }
                        }
                    }

                    is FirValueParameterSymbol -> VisitResult.value(ArgumentValue.Reference(ValueSymbol.Value(symbol)))
                    else -> VisitResult.value(logUnhandled("property access", expression.render()))
                }
            }

            is FirResolvedQualifier -> {
                val classSymbol = unwrapped.symbol
                if (classSymbol == null) {
                    VisitResult.value(logUnhandled("resolved qualifier", expression.render()))
                } else {
                    VisitResult.value(ArgumentValue.Reference(ValueSymbol.ClassRef(classSymbol)))
                }
            }

            is FirAnonymousFunctionExpression -> {
                val lambda = unwrapped.anonymousFunction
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

                VisitResult.value(ArgumentValue.Tree(localsTree, args))
            }

            is FirLiteralExpression -> VisitResult.value(ArgumentValue.Irrelevant)

            is FirFunctionCall -> visitCallImpl(unwrapped)

            is FirSafeCallExpression -> {
                val receiverResult = unwrapped.receiver.toVisitResult()
                val selectorResult = unwrapped.selector.toVisitResult()
                VisitResult(AccessTree.seq(receiverResult.tree, selectorResult.tree), ArgumentValue.Unhandled)
            }

            is FirElvisExpression -> {
                val lhsResult = unwrapped.lhs.toVisitResult()
                val rhsResult = unwrapped.rhs.toVisitResult()
                VisitResult(
                    AccessTree.seq(lhsResult.tree, AccessTree.branch(listOf(lhsResult.tree, rhsResult.tree))),
                    ArgumentValue.Unhandled,
                )
            }

            is FirTypeOperatorCall -> {
                val argResult = unwrapped.arguments.firstOrNull()?.toVisitResult() ?: return VisitResult.value(ArgumentValue.Irrelevant)
                VisitResult(argResult.tree, argResult.value ?: ArgumentValue.Irrelevant)
            }

            is FirBooleanOperatorExpression -> {
                val lhsResult = unwrapped.leftOperand.toVisitResult()
                val rhsResult = unwrapped.rightOperand.toVisitResult()
                VisitResult(AccessTree.seq(lhsResult.tree, rhsResult.tree), ArgumentValue.Irrelevant)
            }

            is FirEqualityOperatorCall -> {
                val trees = unwrapped.arguments.map { it.toVisitResult().tree }
                VisitResult(AccessTree.seq(trees), ArgumentValue.Irrelevant)
            }

            is FirComparisonExpression -> {
                unwrapped.compareToCall.toVisitResult().let {
                    VisitResult(it.tree, ArgumentValue.Irrelevant)
                }
            }

            is FirStringConcatenationCall -> {
                val trees = unwrapped.arguments.map { it.toVisitResult().tree }
                VisitResult(AccessTree.seq(trees), ArgumentValue.Irrelevant)
            }

            is FirCallableReferenceAccess -> VisitResult.value(ArgumentValue.Irrelevant)

            is FirGetClassCall -> {
                val argResult = unwrapped.arguments.firstOrNull()?.toVisitResult()
                VisitResult(argResult?.tree ?: AccessTree.Empty, ArgumentValue.Irrelevant)
            }

            is FirIncrementDecrementExpression -> {
                val operandResult = unwrapped.expression.toVisitResult()
                VisitResult(operandResult.tree, ArgumentValue.Unhandled)
            }

            is FirThrowExpression -> {
                val exceptionResult = unwrapped.exception.toVisitResult()
                VisitResult(exceptionResult.tree, ArgumentValue.Irrelevant)
            }

            is FirSamConversionExpression -> unwrapped.expression.toVisitResult()

            else -> VisitResult.value(logUnhandled("expression", expression.render()))
        }

    private fun logUnhandled(kind: String, rendered: String): ArgumentValue.Unhandled {
        messageCollector.report(
            CompilerMessageSeverity.WARNING,
            "Unhandled $kind: $rendered",
        )
        context.session.mhpFindingsCollector.addWarning(
            functionFqName = currentFunctionFqName,
            key = "UNHANDLED_ARGUMENT_VALUE",
            detail = "$kind: $rendered",
        )

        return ArgumentValue.Unhandled
    }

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
}
