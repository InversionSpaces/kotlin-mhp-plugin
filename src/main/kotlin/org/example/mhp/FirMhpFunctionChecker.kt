package org.example.mhp

import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirSimpleFunctionChecker
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirCall
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.expressions.unwrapExpression
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.isSomeFunctionType
import org.jetbrains.kotlin.fir.visitors.FirVisitor
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.util.OperatorNameConventions

sealed interface CoroutineScope {
    object Current : CoroutineScope
    class Named : CoroutineScope
}

sealed class LambdaCallTree(
    val children: List<LambdaCallTree>
) {
    class Call(val symbol: FirCallableSymbol<*>) : LambdaCallTree(emptyList())
    class Seq(children: List<LambdaCallTree>) : LambdaCallTree(children)
    class Branch(branches: List<LambdaCallTree>) : LambdaCallTree(branches)
    class Repeat(children: List<LambdaCallTree>) : LambdaCallTree(children)
    class Scope(
        val scope: CoroutineScope,
        children: List<LambdaCallTree> = emptyList()
    ) : LambdaCallTree(children)

    fun render(): String = render("")

    private fun render(indent: String): String {
        val marker = when (this) {
            is Call -> "call ${symbol.callableId}"
            is Branch -> "branch"
            is Repeat -> "repeat"
            is Scope -> "scope ${scope.javaClass.simpleName}"
            is Seq -> "seq"
        }

        val prefix = if (indent.isEmpty()) "" else "$indent-> "

        if (children.isEmpty()) return "$prefix$marker"

        val ch = children.joinToString("\n") {
            it.render(if (indent.isEmpty()) "|$indent" else "|   $indent")
        }

        return "$prefix$marker\n$ch"
    }

    companion object {
        private fun <T : LambdaCallTree?> wrapOnlyMultiple(
            children: List<T>,
            wrap: (List<LambdaCallTree>) -> LambdaCallTree
        ): LambdaCallTree? = children
            .filterNotNull()
            .takeIf { it.isNotEmpty() }?.let {
                it.singleOrNull() ?: wrap(it)
            }

        private fun <T : LambdaCallTree?> wrapNonEmpty(
            children: List<T>,
            wrap: (List<LambdaCallTree>) -> LambdaCallTree
        ): LambdaCallTree? = children
            .filterNotNull()
            .takeIf { it.isNotEmpty() }?.let { wrap(it) }

        fun <T : LambdaCallTree?> branch(children: List<T>): LambdaCallTree? =
            wrapNonEmpty(children) { Branch(it) }

        fun <T : LambdaCallTree?> repeat(vararg children: T) =
            repeat(children.toList())

        fun <T : LambdaCallTree?> repeat(children: List<T>): LambdaCallTree? =
            wrapNonEmpty(children) { Repeat(it) }

        fun <T : LambdaCallTree?> seq(vararg children: T) =
            seq(children.toList())

        fun <T : LambdaCallTree?> seq(children: List<T>): LambdaCallTree? =
            wrapOnlyMultiple(children) { Seq(it) }
    }
}

class LambdaCallVisitor(
    private val context: CheckerContext,
    private val messageCollector: MessageCollector
) : FirVisitor<LambdaCallTree?, Unit>() {
    private fun FirElement.toLambdaCallTree(): LambdaCallTree? =
        accept(this@LambdaCallVisitor, Unit)

    override fun visitElement(
        element: FirElement,
        data: Unit
    ): LambdaCallTree? {
        messageCollector.report(CompilerMessageSeverity.INFO, "visit $element")

        val result = when (element) {
            is FirBlock ->  visitBlockImpl(element)
            is FirLoop ->  visitLoopImpl(element)
            is FirWhenExpression ->  visitWhenExpressionImpl(element)
            is FirCall ->  visitCallImpl(element)
            else -> null
        }

        messageCollector.report(
            CompilerMessageSeverity.INFO,
            "visit $element result: ${result?.render()}"
        )

        return result
    }

    fun visitBlockImpl(block: FirBlock): LambdaCallTree? {
        val children = block.statements.map { it.toLambdaCallTree() }

        return LambdaCallTree.seq(children)
    }

    fun visitLoopImpl(loop: FirLoop): LambdaCallTree? {
        val block = loop.block.toLambdaCallTree()

        return LambdaCallTree.repeat(block)
    }

     fun visitWhenExpressionImpl(
         whenExpression: FirWhenExpression
     ): LambdaCallTree? {
        // TODO: Handle conditions
        val branches = whenExpression.branches.map {
            it.result.toLambdaCallTree()
        }

        return LambdaCallTree.branch(branches)
    }

    fun visitCallImpl(
        call: FirCall
    ): LambdaCallTree? {
        if (call !is FirFunctionCall) return null

        if (call is FirImplicitInvokeCall) return LambdaCallTree.Call(
            call.dispatchReceiver?.toResolvedCallableSymbol(context.session) ?: return null
        )

        val callee = call.calleeReference.toResolvedCallableSymbol()

        when (callee?.callableId) {
            FunctionNames.coroutineScope -> {
                messageCollector.report(CompilerMessageSeverity.INFO, "visit coroutineScope")
            }
        }

        return null
    }
}

object FunctionNames {
    val coroutineScope = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("coroutineScope")
    )
}

class FirMhpFunctionChecker(
    private val messageCollector: MessageCollector
) : FirSimpleFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirSimpleFunction) {
        val visitor = LambdaCallVisitor(context, messageCollector)

        declaration.valueParameters.forEach {
            if (it.returnTypeRef.coneType.isSomeFunctionType(context.session)) {
                messageCollector.report(CompilerMessageSeverity.INFO, "param ${it.name}")
            }
        }

        val body = declaration.body ?: return run {
            reporter.reportOn(declaration.source, MhpDiagnostics.DEBUG_INFO, "no body")
        }

        val tree = body.accept(visitor, Unit) ?: return

        messageCollector.report(CompilerMessageSeverity.INFO, "\n${tree.render()}")
    }
}