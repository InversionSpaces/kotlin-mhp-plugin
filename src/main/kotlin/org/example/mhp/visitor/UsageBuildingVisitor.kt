package org.example.mhp.visitor

import org.example.mhp.models.AccessTree
import org.example.mhp.models.AccessTreeVariants
import org.example.mhp.models.ArgumentValue
import org.example.mhp.models.Location
import org.example.mhp.models.Substitution
import org.example.mhp.models.ValueSymbol
import org.example.mhp.models.orEmpty
import org.example.mhp.services.MhpAccessTreeStorage.AccessTreeResult
import org.example.mhp.services.mhpAccessTreeStorage
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirCall
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirResolvedQualifier
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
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
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor

class UsageBuildingVisitor(
    private val context: CheckerContext,
    private val messageCollector: MessageCollector,
) : FirVisitor<AccessTree?, Unit>() {
    private fun FirElement.toLambdaCallTree(): AccessTree? = accept(this@UsageBuildingVisitor, Unit)

    override fun visitElement(
        element: FirElement,
        data: Unit,
    ): AccessTree? = when (element) {
        is FirBlock -> visitBlockImpl(element)
        is FirLoop -> visitLoopImpl(element)
        is FirWhenExpression -> visitWhenExpressionImpl(element)
        is FirCall -> visitCallImpl(element)
        is FirReturnExpression -> element.result.toLambdaCallTree()
        else -> null
    }

    private fun visitBlockImpl(block: FirBlock): AccessTree {
        val children = block.statements.map { it.toLambdaCallTree().orEmpty() }

        return AccessTree.seq(children)
    }

    private fun visitLoopImpl(loop: FirLoop): AccessTree {
        val block = loop.block.toLambdaCallTree().orEmpty()

        val loopLocalProperties = ScopePropertiesCollector.collect(loop.block)
        val localsSet = loopLocalProperties.map { ValueSymbol.rootProperty(it) }.toSet()
        val localsTree = AccessTree.locals(block, localsSet)

        return AccessTree.repeat(localsTree)
    }

    private fun visitWhenExpressionImpl(
        whenExpression: FirWhenExpression,
    ): AccessTree {
        val branches = whenExpression.branches.map {
            val branchTree = it.result.toLambdaCallTree().orEmpty()

            val branchLocalProperties = ScopePropertiesCollector.collect(it.result)
            val localsSet = branchLocalProperties.map { prop -> ValueSymbol.rootProperty(prop) }.toSet()
            AccessTree.locals(branchTree, localsSet)
        }

        return AccessTree.branch(branches)
    }

    @OptIn(SymbolInternals::class)
    private fun visitCallImpl(call: FirCall): AccessTree? {
        if (call !is FirFunctionCall) return null

        if (call is FirImplicitInvokeCall) {
            val symbol = call.dispatchReceiver?.toResolvedCallableSymbol(context.session)
            requireNotNull(symbol) { "ImplicitInvokeCall dispatch receiver has no symbol" }

            val args = call.arguments.map {
                it.toArgumentValue() ?: error("ImplicitInvokeCall argument ${it.render()} has no value")
            }

            val invoke = AccessTree.invoke(symbol, args)
            val sources = call.buildInliningSources()
            return AccessTree.meta(invoke, sources)
        }

        val callee = call.calleeReference.toResolvedFunctionSymbol()
        requireNotNull(callee) { "Call has no resolved callee" }

        val trees = getComputedOr(callee) {
            val body = callee.fir.body
            if (body != null) analyzeFunction(callee, body)
            else {
                messageCollector.report(
                    CompilerMessageSeverity.LOGGING, "Function ${callee.callableId} has no body, synthesizing access"
                )
                AccessTreeVariants.pure(synthesizeAccess(call))
            }
        }

        if (trees == null) {
            messageCollector.report(
                CompilerMessageSeverity.LOGGING, "Call to ${callee.callableId} has no tree, skipping"
            )

            return null
        }

        val tree = trees.pruned

        val parameterSubstitution = call.getParameterSubstitution()
        val parametersSubstitutedTree = tree.substituteParameters(parameterSubstitution)

        val loc = call.getCallSiteLocation()
        val locationTree = parametersSubstitutedTree.prependScopeLocation(loc)

        val sources = call.buildInliningSources()
        val resultTree = AccessTree.meta(locationTree, sources)

        return resultTree
    }

    private fun FirFunctionCall.buildInliningSources(): Map<ValueSymbol, KtSourceElement> = buildMap {
        fun addSource(argExpr: FirExpression) {
            val argValue = argExpr.toArgumentValue() ?: return
            if (argValue !is ArgumentValue.Reference) return
            val source = argExpr.source ?: return
            put(argValue.symbol, source)
        }

        arguments.forEach { addSource(it) }
        extensionReceiver?.let { addSource(it) }
        dispatchReceiver?.let { addSource(it) }
    }

    private fun synthesizeAccess(call: FirFunctionCall): AccessTree {
        val args = buildList {
            call.extensionReceiver?.let {
                val arg = it.toArgumentValue()
                if (arg != null) add(arg)
                else messageCollector.report(
                    CompilerMessageSeverity.LOGGING,
                    "Failed to get argument value for extension receiver ${it.render()}"
                )
            }
            call.dispatchReceiver?.let {
                val arg = it.toArgumentValue()
                if (arg != null) add(arg)
                else messageCollector.report(
                    CompilerMessageSeverity.LOGGING, "Failed to get argument value for dispatch receiver ${it.render()}"
                )
            }
            call.arguments.forEach {
                val arg = it.toArgumentValue()
                if (arg != null) add(arg)
                else messageCollector.report(
                    CompilerMessageSeverity.LOGGING, "Failed to get argument value for argument ${it.render()}"
                )
            }
        }

        return AccessTree.access(args)
    }

    private fun FirFunctionCall.getParameterSubstitution(): Substitution {
        val callee = calleeReference.toResolvedFunctionSymbol()
        requireNotNull(callee) { "Call has no resolved callee" }

        val valueParams = buildMap {
            val mapping = resolvedArgumentMapping
            requireNotNull(mapping) { "Call has no resolved argument mapping" }

            mapping.forEach { (arg, param) ->
                val argValue = arg.toArgumentValue()
                requireNotNull(argValue) { "Failed to get argument value for ${arg.render()}" }

                put(param.symbol, argValue)
            }
        }

        val receiverParams = buildMap {
            val receiverSymbol = callee.receiverParameterSymbol

            extensionReceiver?.let { receiver ->
                requireNotNull(receiverSymbol) {
                    "Function ${callee.callableId} has no receiver parameter"
                }
                val arg = receiver.toArgumentValue()
                requireNotNull(arg) {
                    "Failed to get argument value for extension receiver ${receiver.render()}"
                }

                put(receiverSymbol, arg)
            }
        }

        val classThisParams = buildMap<FirClassLikeSymbol<*>, ArgumentValue> {
            dispatchReceiver?.let { receiver ->
                val classTag = callee.containingClassLookupTag()
                requireNotNull(classTag) {
                    "Function ${callee.callableId} has dispatch receiver but no containing class"
                }
                val classSymbol = classTag.toClassSymbol(context.session)
                requireNotNull(classSymbol) {
                    "Could not resolve class symbol for ${callee.callableId}"
                }
                val arg = receiver.toArgumentValue()
                requireNotNull(arg) {
                    "Failed to get argument value for dispatch receiver ${receiver.render()}"
                }

                put(classSymbol, arg)
            }
        }

        return Substitution(valueParams, receiverParams, classThisParams)
    }

    @OptIn(SymbolInternals::class)
    private fun FirFunctionCall.getCallSiteLocation(): Location {
        val source = requireNotNull(source) { "Call has no source" }
        val fileSymbol = requireNotNull(context.containingFileSymbol) { "No containing file" }
        val fileName = fileSymbol.sourceFile?.name ?: "<unknown>"
        val linesMapping = fileSymbol.fir.sourceFileLinesMapping
        val (line, column) = linesMapping?.getLineAndColumnByOffset(source.startOffset) ?: (0 to 0)
        return Location.Source(fileName, line + 1, column + 1)
    }

    private fun FirExpression.toArgumentValue(): ArgumentValue? = when (val unwrapped = unwrapExpression()) {
        is FirThisReceiverExpression -> {
            val boundSymbol = unwrapped.calleeReference.boundSymbol
            requireNotNull(boundSymbol) { "This receiver expression ${render()} has no bound symbol" }

            ArgumentValue.fromSymbol(boundSymbol)
        }

        is FirPropertyAccessExpression -> {
            val symbol = unwrapped.toResolvedCallableSymbol()
            requireNotNull(symbol) { "Property access expression ${render()} has no symbol" }
            when (symbol) {
                is FirPropertySymbol -> {
                    val receiver = unwrapped.dispatchReceiver
                    val prop =
                        if (receiver == null) ValueSymbol.rootProperty(symbol)
                        else {
                            val rootArg = receiver.toArgumentValue() ?: return null
                            val root = (rootArg as? ArgumentValue.Reference)?.symbol ?: return null

                            ValueSymbol.Property(root, symbol)
                        }

                    ArgumentValue.Reference(prop)
                }

                is FirValueParameterSymbol -> ArgumentValue.Reference(ValueSymbol.Value(symbol))
                else -> null
            }
        }

        is FirResolvedQualifier -> {
            val classSymbol = unwrapped.symbol ?: return null

            ArgumentValue.Reference(ValueSymbol.ClassRef(classSymbol))
        }

        is FirAnonymousFunctionExpression -> {
            val lambda = unwrapped.anonymousFunction
            val lambdaBody = lambda.body
            requireNotNull(lambdaBody) { "Lambda ${lambda.symbol} has no body" }

            val lambdaLocalProperties = ScopePropertiesCollector.collect(lambdaBody)

            val bodyTree = lambdaBody.toLambdaCallTree()
            requireNotNull(bodyTree) { "Lambda ${lambda.symbol} has no tree" }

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

            ArgumentValue.Tree(localsTree, args)
        }

        is FirLiteralExpression -> ArgumentValue.Irrelevant

        else -> null
    }

    private fun analyzeFunction(
        symbol: FirFunctionSymbol<*>,
        body: FirBlock,
    ): AccessTreeVariants? {
        val storage = context.session.mhpAccessTreeStorage

        storage.startComputing(symbol)
        val tree = body.toLambdaCallTree()
        if (tree != null) {
            return storage.finishComputing(symbol, tree)
        } else {
            storage.markFailed(symbol, "Function ${symbol.callableId} body produced no access tree")
            return null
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
            is AccessTreeResult.Failed -> error(result.reason)
            is AccessTreeResult.NotFound -> otherwise()
        }
    }
}
