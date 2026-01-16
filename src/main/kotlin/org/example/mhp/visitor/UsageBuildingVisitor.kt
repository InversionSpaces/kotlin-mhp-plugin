package org.example.mhp.visitor

import org.example.mhp.FunctionNames
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.ScopeId
import org.example.mhp.models.UsageTree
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
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.expressions.unwrapExpression
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.references.toResolvedFunctionSymbol
import org.jetbrains.kotlin.fir.render
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor

class UsageBuildingVisitor(
    private val context: CheckerContext,
    private val messageCollector: MessageCollector
) : FirVisitor<UsageTree?, Unit>() {
    private fun FirElement.toLambdaCallTree(): UsageTree? =
        accept(this@UsageBuildingVisitor, Unit)

    override fun visitElement(
        element: FirElement,
        data: Unit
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
        whenExpression: FirWhenExpression
    ): UsageTree? {
        // TODO: Handle conditions
        val branches = whenExpression.branches.map {
            it.result.toLambdaCallTree()
        }

        return UsageTree.branch(branches)
    }

    fun visitCallImpl(
        call: FirCall
    ): UsageTree? {
        if (call !is FirFunctionCall) return null

        if (call is FirImplicitInvokeCall) return UsageTree.Call(
            call.dispatchReceiver?.toResolvedCallableSymbol(context.session) ?: return null
        )

        val callee = call.calleeReference.toResolvedFunctionSymbol()

        return when (callee?.callableId) {
            FunctionNames.coroutineScope -> {
                messageCollector.report(CompilerMessageSeverity.INFO, "visit coroutineScope")

                visitCoroutineScope(call)
            }

            FunctionNames.launch -> {
                messageCollector.report(CompilerMessageSeverity.INFO, "visit launch")

                return visitLaunch(call)
            }

            else -> callee?.let { getUsageTree(it) }
        }
    }

    @OptIn(SymbolInternals::class)
    private fun visitCoroutineScope(call: FirFunctionCall): UsageTree? {
        val arg = call.argumentList.arguments.singleOrNull()?.unwrapExpression()

        require(arg is FirAnonymousFunctionExpression) {
            "Expected anonymous function as coroutineScope argument, got $arg"
        }

        messageCollector.report(CompilerMessageSeverity.INFO, "visit coroutineScope arg: ${arg.render()}")

        val body = arg.anonymousFunction.body
        requireNotNull(body) { "Anonymous function body is null" }

        val receiverSymbol = arg.anonymousFunction.receiverParameter?.symbol
        requireNotNull(receiverSymbol) { "Anonymous function receiver is null" }

        val source = call.source
        requireNotNull(source) { "coroutineScope call has no source" }

        val fileSymbol = context.containingFileSymbol
        requireNotNull(fileSymbol) { "No containing file" }

        val fileName = fileSymbol.sourceFile?.name ?: "<unknown>"
        val linesMapping = fileSymbol.fir.sourceFileLinesMapping
        val (line, column) = linesMapping?.getLineAndColumnByOffset(source.startOffset) ?: (0 to 0)

        val scopeId = ScopeId(fileName, line + 1, column + 1)
        val definedScope = CoroutineScope.Defined(scopeId)

        messageCollector.report(CompilerMessageSeverity.INFO, "visit coroutineScope scope: $scopeId")

        val bodyTree = body.toLambdaCallTree()
        val resolvedTree = bodyTree?.replaceReceiverScope(receiverSymbol, definedScope)

        return UsageTree.scope(resolvedTree, definedScope)
    }

    @OptIn(SymbolInternals::class)
    private fun visitLaunch(call: FirFunctionCall): UsageTree? {
        val arg = call.argumentList.arguments.lastOrNull()?.unwrapExpression()

        require(arg is FirAnonymousFunctionExpression) {
            "Expected anonymous function as launch argument, got $arg"
        }

        messageCollector.report(CompilerMessageSeverity.INFO, "visit launch arg: ${arg.render()}")

        val body = arg.anonymousFunction.body
        requireNotNull(body) { "Anonymous function body is null" }

        val argReceiverSymbol = arg.anonymousFunction.receiverParameter?.symbol
        requireNotNull(argReceiverSymbol) { "Launch lambda arg receiver is null" }

        val receiver = call.extensionReceiver
        requireNotNull(receiver) { "Launch call has no extension receiver" }

        val launchScope = scopeFromThisReceiver(receiver)

        messageCollector.report(CompilerMessageSeverity.INFO, "visit launch scope: ${launchScope.render()}")

        val bodyTree = body.toLambdaCallTree()
        val resolvedTree = bodyTree?.replaceReceiverScope(argReceiverSymbol, launchScope)

        return UsageTree.launch(resolvedTree, launchScope)
    }

    private fun scopeFromThisReceiver(
        receiver: FirExpression,
    ): CoroutineScope {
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

    fun getUsageTree(function: FirFunction): UsageTree? {
        val storage = context.session.mhpUsageTreeStorage
        val symbol = function.symbol

        return when (val result = storage.get(symbol)) {
            is UsageTreeResult.Found -> result.tree
            is UsageTreeResult.Recursive -> error("Recursive function detected: ${symbol.callableId}")
            is UsageTreeResult.NotFound -> {
                val body = function.body ?: return null

                storage.startComputing(symbol)
                val tree = body.toLambdaCallTree()
                storage.finishComputing(symbol, tree)

                tree
            }
        }
    }

    @OptIn(SymbolInternals::class)
    private fun getUsageTree(symbol: FirFunctionSymbol<*>): UsageTree? =
        getUsageTree(symbol.fir)
}
