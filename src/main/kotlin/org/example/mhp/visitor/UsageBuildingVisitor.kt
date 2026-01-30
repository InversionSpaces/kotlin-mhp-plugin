package org.example.mhp.visitor

import org.example.mhp.models.ArgumentValue
import org.example.mhp.models.AccessTree
import org.example.mhp.models.ParameterSymbol
import org.example.mhp.models.Substitution
import org.example.mhp.models.SubstitutionValue
import org.example.mhp.services.MhpAccessTreeStorage.AccessTreeResult
import org.example.mhp.services.mhpAccessTreeStorage
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirCall
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.resolvedArgumentMapping
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.expressions.unwrapExpression
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.render
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor

class UsageBuildingVisitor(
    private val context: CheckerContext,
    private val messageCollector: MessageCollector,
) : FirVisitor<AccessTree?, Unit>() {
    private fun FirElement.toLambdaCallTree(): AccessTree? =
        accept(this@UsageBuildingVisitor, Unit)

    override fun visitElement(
        element: FirElement,
        data: Unit,
    ): AccessTree? {
        messageCollector.report(CompilerMessageSeverity.INFO, "visit $element")

        val result = when (element) {
            is FirBlock -> visitBlockImpl(element)
            is FirLoop -> visitLoopImpl(element)
            is FirWhenExpression -> visitWhenExpressionImpl(element)
            is FirCall -> visitCallImpl(element)
            is FirReturnExpression -> element.result.toLambdaCallTree()
            else -> null
        }

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "visit $element\nresult:\n${result?.render()}"
        )

        return result
    }

    private fun visitBlockImpl(block: FirBlock): AccessTree? {
        val children = block.statements.map { it.toLambdaCallTree() }

        return AccessTree.seq(children)
    }

    private fun visitLoopImpl(loop: FirLoop): AccessTree? {
        val block = loop.block.toLambdaCallTree()

        return AccessTree.repeat(block)
    }

    private fun visitWhenExpressionImpl(
        whenExpression: FirWhenExpression,
    ): AccessTree? {
        val branches = whenExpression.branches.map {
            it.result.toLambdaCallTree()
        }

        return AccessTree.branch(branches)
    }

    @OptIn(SymbolInternals::class)
    private fun visitCallImpl(call: FirCall): AccessTree? {
        if (call !is FirFunctionCall) return null

        if (call is FirImplicitInvokeCall) {
            val symbol = call.dispatchReceiver?.toResolvedCallableSymbol(context.session)
            requireNotNull(symbol) { "ImplicitInvokeCall dispatch receiver has no symbol" }

            val args = call.arguments.map { arg ->
                when (val unwrapped = arg.unwrapExpression()) {
                    is FirThisReceiverExpression -> {
                        val thisRef = unwrapped.calleeReference
                        val boundSymbol = thisRef.boundSymbol
                        requireNotNull(boundSymbol) { "This receiver has no bound symbol" }
                        val parameter = ArgumentValue.fromSymbol(boundSymbol)
                        requireNotNull(parameter) { "This receiver has unexpected symbol" }
                        parameter
                    }

                    is FirPropertyAccessExpression -> {
                        val symbol = unwrapped.toResolvedCallableSymbol()
                        requireNotNull(symbol) { "Property access expression ${unwrapped.render()} has no symbol" }
                        val parameter = ArgumentValue.fromSymbol(symbol)
                        requireNotNull(parameter) { "Property access expression ${unwrapped.render()} has unexpected symbol" }
                        parameter
                    }

                    else -> error("Unsupported argument: $unwrapped")
                }
            }

            return AccessTree.Access(symbol, args)
        }

        val callee = call.calleeReference.toResolvedFunctionSymbol()
        requireNotNull(callee) { "Call has no resolved callee" }

        val tree = getAccessTree(callee)
        requireNotNull(tree) { "Function ${callee.callableId} has no tree" }

        val parameterSubstitution = call.getParameterSubstitution()
        val parametersSubstitutedTree = tree.substituteParameters(parameterSubstitution)

        val (fileName, line, column) = getCallSiteLocation(call)
        val resultTree = parametersSubstitutedTree.prependScopeId(fileName, line, column)

        return resultTree
    }

    private fun FirFunctionCall.getParameterSubstitution(): Substitution {
        val valueParams = buildMap {
            val mapping = resolvedArgumentMapping
            requireNotNull(mapping) { "Call has no resolved argument mapping" }

            mapping.forEach { (arg, param) ->
                when (val unwrapped = arg.unwrapExpression()) {
                    is FirAnonymousFunctionExpression -> {
                        val lambda = unwrapped.anonymousFunction
                        val lambdaBody = lambda.body
                        requireNotNull(lambdaBody) { "Lambda ${lambda.symbol} has no body" }

                        val bodyTree = lambdaBody.toLambdaCallTree()
                        requireNotNull(bodyTree) { "Lambda ${lambda.symbol} has no tree" }

                        val args = buildList {
                            lambda.receiverParameter?.let {
                                add(ParameterSymbol.Receiver(it.symbol))
                            }
                            lambda.valueParameters.forEach {
                                add(ParameterSymbol.Value(it.symbol))
                            }
                        }

                        put(param.symbol, SubstitutionValue.ToTree(bodyTree, args))
                    }

                    is FirPropertyAccessExpression -> {
                        val symbol = unwrapped.toResolvedCallableSymbol()
                        require(symbol is FirValueParameterSymbol) {
                            "Property access expression ${unwrapped.render()} is not a value parameter"
                        }
                        val parameter = ParameterSymbol.Value(symbol)

                        put(param.symbol, SubstitutionValue.ToParameter(parameter))
                    }

                    else -> error("Unsupported argument: $unwrapped")
                }
            }
        }

        val receiverParams = buildMap {
            val callee = calleeReference.toResolvedFunctionSymbol()
            requireNotNull(callee) { "Call has no resolved callee" }
            val receiverSymbol = callee.receiverParameterSymbol

            extensionReceiver?.let { receiver ->
                requireNotNull(receiverSymbol) { "Callee ${callee.callableId} has no receiver parameter" }
                val parameter = receiver.toParameterSymbol()
                put(receiverSymbol, SubstitutionValue.ToParameter(parameter))
            }
        }

        return Substitution(valueParams, receiverParams)
    }

    @OptIn(SymbolInternals::class)
    private fun getCallSiteLocation(call: FirFunctionCall): Triple<String, Int, Int> {
        val source = requireNotNull(call.source) { "Call has no source" }
        val fileSymbol = requireNotNull(context.containingFileSymbol) { "No containing file" }
        val fileName = fileSymbol.sourceFile?.name ?: "<unknown>"
        val linesMapping = fileSymbol.fir.sourceFileLinesMapping
        val (line, column) = linesMapping?.getLineAndColumnByOffset(source.startOffset) ?: (0 to 0)
        return Triple(fileName, line + 1, column + 1)
    }

    private fun FirExpression.toParameterSymbol(): ParameterSymbol {
        return when (val unwrapped = unwrapExpression()) {
            is FirThisReceiverExpression -> {
                val boundSymbol = unwrapped.calleeReference.boundSymbol
                require(boundSymbol is FirReceiverParameterSymbol) {
                    "This receiver expression ${unwrapped.render()} has unexpected symbol $boundSymbol"
                }
                ParameterSymbol.Receiver(boundSymbol)
            }
            is FirPropertyAccessExpression -> {
                val symbol = unwrapped.toResolvedCallableSymbol()
                require(symbol is FirValueParameterSymbol) {
                    "Property access expression ${unwrapped.render()} has unexpected symbol $symbol"
                }
                ParameterSymbol.Value(symbol)
            }
            else -> error("Unsupported expression for parameter symbol: $unwrapped")
        }
    }

    @OptIn(SymbolInternals::class)
    private fun analyzeFunction(symbol: FirFunctionSymbol<*>): AccessTree? {
        val storage = context.session.mhpAccessTreeStorage
        val body = symbol.fir.body
        requireNotNull(body) {
            "Function ${symbol.callableId} has no body"
        }

        storage.startComputing(symbol)
        val tree = body.toLambdaCallTree()
        storage.finishComputing(symbol, tree)

        return tree
    }

    fun getAccessTree(function: FirFunction): AccessTree? =
        getAccessTree(function.symbol)

    fun getAccessTree(symbol: FirFunctionSymbol<*>): AccessTree? {
        val storage = context.session.mhpAccessTreeStorage

        return when (val result = storage.get(symbol)) {
            is AccessTreeResult.Found -> result.tree
            is AccessTreeResult.Recursive -> error("Recursive function detected: ${symbol.callableId}")
            is AccessTreeResult.NotFound -> analyzeFunction(symbol)
        }
    }
}
