package org.jetbrains.kotlin.mhp.handlers

import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.ClassReference
import org.jetbrains.kotlin.mhp.models.ClassThis
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ExpressionValue
import org.jetbrains.kotlin.mhp.models.PropertyReference
import org.jetbrains.kotlin.mhp.models.ReceiverParameter
import org.jetbrains.kotlin.mhp.models.SyntheticValue
import org.jetbrains.kotlin.mhp.models.SyntheticValue.FreshCoroutineScope
import org.jetbrains.kotlin.mhp.models.ValueParameter
import org.jetbrains.kotlin.mhp.models.ValueSymbol

class SExprSerializer(
    private val treeArgumentNumber: (ArgumentValue.Tree) -> Int,
) : AccessTree.Visitor<Int, String>() {
    private val scopeNames: MutableMap<FreshCoroutineScope, String> = mutableMapOf()
    private var scopeCounter: Int = 0

    fun serialize(tree: AccessTree): String = visit(tree, 0)

    override fun visitEmpty(data: Int): String = "${prefix(data)}(empty)"

    override fun visitAccess(
        access: AccessTree.Access,
        data: Int,
    ): String {
        val vars = access.vars.joinToString(" ") { serializeArgument(it) }
        val type = access.type.name.lowercase()
        return if (vars.isEmpty()) "${prefix(data)}($type)" else "${prefix(data)}($type $vars)"
    }

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: Int,
    ): String = serializeBranching(branch, "branch", data)

    override fun visitCall(
        call: AccessTree.Call,
        data: Int,
    ): String = "${prefix(data)}(call ${call.symbol.callableId} ${serializeArguments(call.arguments)})"

    override fun visitContext(
        context: AccessTree.Context,
        data: Int,
    ): String = serializeWrapping(context, "context ${serializeContext(context.context)}", data)

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: Int,
    ): String {
        val name = serializeValueSymbol(invoke.symbol)
        val args = invoke.args.joinToString(" ") { serializeArgument(it) }
        return if (args.isEmpty()) "${prefix(data)}(call $name)" else "${prefix(data)}(call $name $args)"
    }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: Int,
    ): String {
        val context = if (launch.context == CoroutineContext.Current) "" else " ${serializeContext(launch.context)}"
        return serializeWrapping(launch, "launch ${serializeScope(launch.scope)}$context", data)
    }

    override fun visitLocals(
        locals: AccessTree.Meta.Locals,
        data: Int,
    ): String {
        val symbols = locals.locals.joinToString(" ") { serializeValueSymbol(it) }
        return serializeWrapping(locals, "meta locals $symbols", data)
    }

    override fun visitSources(
        sources: AccessTree.Meta.Sources,
        data: Int,
    ): String {
        val keys = sources.sources.keys.joinToString(" ") { serializeValueSymbol(it) }
        val suffix = if (keys.isEmpty()) "" else " $keys"
        return serializeWrapping(sources, "meta sources$suffix", data)
    }

    override fun visitRepeat(
        repeat: AccessTree.Repeat,
        data: Int,
    ): String = serializeWrapping(repeat, "repeat", data)

    override fun visitScope(
        scope: AccessTree.Scope,
        data: Int,
    ): String = serializeWrapping(scope, "scope ${serializeScope(scope.scope)}", data)

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: Int,
    ): String = serializeBranching(seq, "seq", data)

    private fun serializeBranching(
        tree: AccessTree,
        tag: String,
        indent: Int,
    ): String {
        val prefix = prefix(indent)
        val children = tree.children.joinToString("\n") { visit(it, indent + 1) }
        return "$prefix($tag\n$children\n$prefix)"
    }

    private fun serializeWrapping(
        tree: AccessTree.Unary,
        header: String,
        indent: Int,
    ): String {
        val child = visit(tree.child, indent + 1)
        val prefix = prefix(indent)
        return "$prefix($header\n$child\n$prefix)"
    }

    private fun serializeArguments(arguments: CallArgumentMapping): String {
        fun serializeEntries(include: (ValueSymbol) -> Boolean): String =
            arguments.entries()
                .filter { (symbol) -> include(symbol) }
                .joinToString(" ") { (symbol, value) ->
                    "(${serializeValueSymbol(symbol)} ${serializeArgument(value)})"
                }

        val entries = buildList {
            val values = serializeEntries { it is ValueParameter }
            if (values.isNotEmpty()) {
                add("(values $values)")
            }
            val receivers = serializeEntries { it is ReceiverParameter }
            if (receivers.isNotEmpty()) {
                add("(receivers $receivers)")
            }
            val classThis = serializeEntries { it is ClassThis }
            if (classThis.isNotEmpty()) {
                add("(class-this $classThis)")
            }
        }

        return if (entries.isEmpty()) "(arguments)" else "(arguments ${entries.joinToString(" ")})"
    }

    private fun scopeName(scope: FreshCoroutineScope): String = scopeNames.getOrPut(scope) { "scope-${scopeCounter++}" }

    private fun serializeValueSymbol(symbol: ValueSymbol): String =
        when (symbol) {
            is ValueParameter -> symbol.symbol.name.asString()
            is ReceiverParameter -> "<receiver>"
            is PropertyReference -> {
                val root = symbol.root?.let { serializeValueSymbol(it) + "." } ?: ""
                root + symbol.symbol.name.asString()
            }
            is FreshCoroutineScope -> scopeName(symbol)
            SyntheticValue.InheritedCoroutineContext -> "<inherited context>"
            is ExpressionValue -> "dynamic:${symbol.location}"
            is ClassReference ->
                symbol.symbol.classId.shortClassName
                    .asString()
            is ClassThis -> "this@${symbol.symbol.classId.shortClassName.asString()}"
        }

    private fun serializeScope(scope: CoroutineScope): String =
        when (scope) {
            is CoroutineScope.Current -> "current"
            is CoroutineScope.Reference ->
                if (scope.symbol is FreshCoroutineScope) serializeValueSymbol(scope.symbol) else "param:${serializeValueSymbol(scope.symbol)}"
            is CoroutineScope.Unknown -> "unknown-scope"
        }

    private fun serializeContext(context: CoroutineContext): String =
        when (context) {
            is CoroutineContext.Current -> "current-context"
            is CoroutineContext.Reference -> serializeValueSymbol(context.symbol)
            is CoroutineContext.Unknown -> "unknown-context"
        }

    private fun serializeArgument(argument: ArgumentValue): String =
        when (argument) {
            is ArgumentValue.Reference -> serializeValueSymbol(argument.symbol)
            is ArgumentValue.Tree -> "<tree-argument#${treeArgumentNumber(argument)}>"
            is ArgumentValue.Irrelevant -> "*"
            is ArgumentValue.Unhandled -> "?"
        }

    private fun prefix(indent: Int): String = TAB.repeat(indent)

    companion object {
        const val TAB = "  "
    }
}
