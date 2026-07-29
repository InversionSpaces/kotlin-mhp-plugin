package org.jetbrains.kotlin.mhp.handlers

import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.ValueSymbol

class SExprSerializer {
    private val scopeNames: MutableMap<ScopeId, String> = mutableMapOf()
    private var scopeCounter: Int = 0

    fun serialize(tree: AccessTree): String = serializeNode(tree, indent = 0)

    private fun serializeNode(
        tree: AccessTree,
        indent: Int,
    ): String {
        val prefix = TAB.repeat(indent)
        return when (tree) {
            is AccessTree.Empty -> "$prefix(empty)"

            is AccessTree.Access -> {
                val vars = tree.vars.joinToString(" ") { serializeArg(it) }
                if (vars.isEmpty()) "$prefix(access)" else "$prefix(access $vars)"
            }

            is AccessTree.Invoke -> {
                val name = serializeValueSymbol(tree.symbol)
                val args = tree.args.joinToString(" ") { serializeArg(it) }
                if (args.isEmpty()) "$prefix(call $name)" else "$prefix(call $name $args)"
            }

            is AccessTree.Call ->
                serializeCall(tree, indent)

            is AccessTree.Seq -> serializeBranching(tree, "seq", indent)
            is AccessTree.Branch -> serializeBranching(tree, "branch", indent)
            is AccessTree.Repeat -> serializeWrapping(tree, "repeat", indent)

            is AccessTree.Scope -> {
                val name = scopeName(tree.scope)
                serializeWrapping(tree, "scope $name", indent)
            }

            is AccessTree.Launch -> {
                val scope = serializeScope(tree.scope)
                serializeWrapping(tree, "launch $scope", indent)
            }

            is AccessTree.Context -> {
                val ctx = serializeContext(tree.context)
                serializeWrapping(tree, "context $ctx", indent)
            }

            is AccessTree.Meta.Sources -> {
                val keys = tree.sources.keys.joinToString(" ") { serializeValueSymbol(it) }
                val suffix = if (keys.isEmpty()) "" else " $keys"
                serializeWrapping(tree, "meta sources$suffix", indent)
            }

            is AccessTree.Meta.Locals -> {
                val symbols = tree.locals.joinToString(" ") { serializeValueSymbol(it) }
                serializeWrapping(tree, "meta locals $symbols", indent)
            }

            is AccessTree.Meta.Inlined -> serializeWrapping(tree, "meta inlined", indent)
        }
    }

    private fun serializeBranching(
        tree: AccessTree,
        tag: String,
        indent: Int,
    ): String {
        val prefix = TAB.repeat(indent)
        val childrenStr = tree.children.joinToString("\n") { serializeNode(it, indent + 1) }
        return "$prefix($tag\n$childrenStr\n$prefix)"
    }

    private fun serializeWrapping(
        tree: AccessTree.Unary,
        header: String,
        indent: Int,
    ): String {
        val childStr = serializeNode(tree.child, indent + 1)
        return serializeWrapping(childStr, header, indent)
    }

    private fun serializeCall(
        tree: AccessTree.Call,
        indent: Int,
    ): String {
        val prefix = TAB.repeat(indent)
        return "$prefix(call ${tree.symbol.callableId} ${serializeArguments(tree.arguments)})"
    }

    private fun serializeArguments(arguments: CallArgumentMapping): String {
        fun serializeEntries(include: (ValueSymbol) -> Boolean): String =
            arguments.bindings.entries
                .filter { include(it.key) }
                .joinToString(" ") { (symbol, value) ->
                    "(${serializeValueSymbol(symbol)} ${serializeCallArgument(value)})"
                }

        val entries =
            buildList {
                val values = serializeEntries { it is ValueSymbol.Value }
                if (values.isNotEmpty()) {
                    add("(values $values)")
                }
                val receivers = serializeEntries { it is ValueSymbol.Receiver }
                if (receivers.isNotEmpty()) {
                    add("(receivers $receivers)")
                }
                val classThis = serializeEntries { it is ValueSymbol.ClassThis }
                if (classThis.isNotEmpty()) {
                    add("(class-this $classThis)")
                }
            }

        return if (entries.isEmpty()) "(arguments)" else "(arguments ${entries.joinToString(" ")})"
    }

    private fun serializeWrapping(
        sub: String,
        header: String,
        indent: Int,
    ): String {
        val prefix = TAB.repeat(indent)
        return "$prefix($header\n$sub\n$prefix)"
    }

    private fun scopeName(id: ScopeId): String = scopeNames.getOrPut(id) { "scope-${scopeCounter++}" }

    private fun serializeValueSymbol(vs: ValueSymbol): String =
        when (vs) {
            is ValueSymbol.Value -> vs.symbol.name.asString()
            is ValueSymbol.Receiver -> "<receiver>"
            is ValueSymbol.Property -> {
                val rootStr = vs.root?.let { serializeValueSymbol(it) + "." } ?: ""
                rootStr + vs.symbol.name.asString()
            }
            is ValueSymbol.ClassRef ->
                vs.symbol.classId.shortClassName
                    .asString()
            is ValueSymbol.ClassThis -> "this@${vs.symbol.classId.shortClassName.asString()}"
        }

    private fun serializeScope(scope: CoroutineScope): String =
        when (scope) {
            is CoroutineScope.Current -> "current"
            is CoroutineScope.Defined -> scopeName(scope.id)
            is CoroutineScope.Reference -> "param:${serializeValueSymbol(scope.symbol)}"
            is CoroutineScope.Unknown -> "unknown-scope"
        }

    private fun serializeContext(ctx: CoroutineContext): String =
        when (ctx) {
            is CoroutineContext.Current -> "current-context"
            is CoroutineContext.Reference -> serializeValueSymbol(ctx.symbol)
            is CoroutineContext.Unknown -> "unknown-context"
        }

    private fun serializeArg(arg: ArgumentValue): String =
        when (arg) {
            is ArgumentValue.Reference -> serializeValueSymbol(arg.symbol)
            is ArgumentValue.Scope -> scopeName(arg.scope)
            is ArgumentValue.Tree -> serialize(arg.tree)
            is ArgumentValue.Irrelevant -> "*"
            is ArgumentValue.Unhandled -> "?"
        }

    private fun serializeCallArgument(arg: ArgumentValue): String =
        if (arg is ArgumentValue.Tree && arg.tree is AccessTree.Meta.Inlined) {
            "<lambda>"
        } else {
            serializeArg(arg)
        }

    companion object {
        const val TAB = "  "
    }
}
