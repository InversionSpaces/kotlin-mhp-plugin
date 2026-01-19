package org.example.mhp.visitor

import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.UsageTree
import org.example.mhp.models.UsageTreeTemplate
import org.example.mhp.services.MhpUsageTreeStorage.UsageTreeResult
import org.example.mhp.services.mhpUsageTreeStorage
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
import org.jetbrains.kotlin.fir.expressions.impl.FirResolvedArgumentList
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.expressions.unwrapExpression
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor

class UsageBuildingVisitor(
    private val context: CheckerContext,
    private val messageCollector: MessageCollector,
) : FirVisitor<UsageTree?, Unit>() {
    private fun FirElement.toLambdaCallTree(): UsageTree? =
        accept(this@UsageBuildingVisitor, Unit)

    override fun visitElement(
        element: FirElement,
        data: Unit,
    ): UsageTree? {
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
            "visit $element result: ${result?.render()}"
        )

        return result
    }

    fun visitBlockImpl(block: FirBlock): UsageTree? {
        val children = block.statements.map { it.toLambdaCallTree() }

        return UsageTree.seq(children)
    }

    fun visitLoopImpl(loop: FirLoop): UsageTree? {
        val block = loop.block.toLambdaCallTree()

        return UsageTree.repeat(block)
    }

    fun visitWhenExpressionImpl(
        whenExpression: FirWhenExpression,
    ): UsageTree? {
        val branches = whenExpression.branches.map {
            it.result.toLambdaCallTree()
        }

        return UsageTree.branch(branches)
    }

    @OptIn(SymbolInternals::class)
    fun visitCallImpl(call: FirCall): UsageTree? {
        if (call !is FirFunctionCall) return null

        if (call is FirImplicitInvokeCall) {
            return UsageTree.Call(
                requireNotNull(call.dispatchReceiver?.toResolvedCallableSymbol(context.session)) {
                    "ImplicitInvokeCall dispatch receiver has no symbol"
                }
            )
        }

        val callee = call.calleeReference.toResolvedFunctionSymbol()
        requireNotNull(callee) { "Call has no resolved callee" }

        val template = getUsageTreeTemplate(callee)
        requireNotNull(template) { "Function ${callee.callableId} has no template" }

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "visitCallImpl: ${callee.callableId}, template tree:\n${template.tree.render()}"
        )

        val receiverReplacedTemplate = template.replaceCalleeReceiverScope(call, callee)
        val parameterSubstitution = getParameterSubstitution(call, callee, template)
        val parametersSubstitutedTree = receiverReplacedTemplate.tree.substituteParameters(parameterSubstitution)

        val (fileName, line, column) = getCallSiteLocation(call)
        val resultTree = parametersSubstitutedTree.prependScopeId(fileName, line, column)

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "visitCallImpl: ${callee.callableId}, result tree: ${resultTree.render()}"
        )

        return resultTree
    }

    private fun getParameterSubstitution(
        call: FirFunctionCall,
        callee: FirFunctionSymbol<*>,
        template: UsageTreeTemplate
    ): Map<FirValueParameterSymbol, UsageTree> {
        val argumentList = call.argumentList
        require(argumentList is FirResolvedArgumentList) {
            "Expected resolved argument list, got $argumentList"
        }

        val substitutions = mutableMapOf<FirValueParameterSymbol, UsageTree>()
        for ((arg, param) in argumentList.mapping) {
            val paramSymbol = param.symbol
            when (val unwrapped = arg.unwrapExpression()) {
                is FirAnonymousFunctionExpression -> {
                    val lambda = unwrapped.anonymousFunction
                    val lambdaReceiverSymbol = lambda.receiverParameter?.symbol
                    val lambdaBody = lambda.body
                    requireNotNull(lambdaBody) { "Lambda ${lambda.symbol} has no body" }

                    val bodyTree = lambdaBody.toLambdaCallTree() ?: run {
                        messageCollector.report(
                            CompilerMessageSeverity.WARNING,
                            "Lambda ${lambda.symbol} has no body tree"
                        )
                        continue
                    }

                    val targetScope = template.receiverScopes[paramSymbol]
                    substitutions[paramSymbol] = if (lambdaReceiverSymbol != null && targetScope != null) {
                        bodyTree.replaceReceiverScope(lambdaReceiverSymbol, targetScope)
                    } else bodyTree
                }
                else -> messageCollector.report(
                    CompilerMessageSeverity.WARNING,
                    "Unsupported argument skipped: $unwrapped"
                )
            }
        }

        return substitutions
    }

    private fun UsageTreeTemplate.replaceCalleeReceiverScope(
        call: FirFunctionCall,
        callee: FirFunctionSymbol<*>
    ): UsageTreeTemplate {
        val functionReceiverSymbol = callee.receiverParameterSymbol ?: return this
        val extensionReceiver = requireNotNull(call.extensionReceiver) {
            "Extension function ${callee.callableId} called without extension receiver"
        }
        val resolvedScope = scopeFromThisReceiver(extensionReceiver)

        return replaceReceiverScope(functionReceiverSymbol, resolvedScope)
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

    private fun scopeFromThisReceiver(receiver: FirExpression): CoroutineScope {
        require(receiver is FirThisReceiverExpression) {
            "Expected this receiver expression, got $receiver"
        }

        val thisRef = receiver.calleeReference
        val boundSymbol = thisRef.boundSymbol
        require(boundSymbol is FirReceiverParameterSymbol) {
            "Expected this receiver bound symbol, got $boundSymbol"
        }

        return CoroutineScope.ReceiverScope(boundSymbol)
    }

    @OptIn(SymbolInternals::class)
    private fun analyzeFunction(symbol: FirFunctionSymbol<*>): UsageTreeTemplate {
        val storage = context.session.mhpUsageTreeStorage
        val body = symbol.fir.body
        requireNotNull(body) {
            "Function ${symbol.callableId} has no body"
        }

        storage.startComputing(symbol)
        val tree = body.toLambdaCallTree()
        val template = UsageTreeTemplate(tree, emptyMap())
        storage.finishComputing(symbol, template)

        return template
    }

    fun getUsageTree(function: FirFunction): UsageTree? =
        getUsageTreeTemplate(function.symbol)?.tree

    fun getUsageTreeTemplate(symbol: FirFunctionSymbol<*>): UsageTreeTemplate? {
        val storage = context.session.mhpUsageTreeStorage

        return when (val result = storage.get(symbol)) {
            is UsageTreeResult.Found -> result.template
            is UsageTreeResult.Recursive -> error("Recursive function detected: ${symbol.callableId}")
            is UsageTreeResult.NotFound -> analyzeFunction(symbol)
        }
    }
}
