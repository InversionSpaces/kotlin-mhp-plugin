package org.example.mhp.visitor

import org.example.mhp.FunctionNames
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.ScopeId
import org.example.mhp.models.UsageTree
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirCall
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.expressions.unwrapExpression
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.render
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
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

        val callee = call.calleeReference.toResolvedCallableSymbol()

        when (callee?.callableId) {
            FunctionNames.coroutineScope -> {
                messageCollector.report(CompilerMessageSeverity.INFO, "visit coroutineScope")

                return visitCoroutineScope(call)
            }
        }

        return null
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
}
