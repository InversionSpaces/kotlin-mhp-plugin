package org.jetbrains.kotlin.mhp.handlers

import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol

fun AccessTree.toSExpr(): String = SExprSerializer().serialize(this)

class SExprSerializer {
    private val scopeNames: MutableMap<ScopeId, String> = mutableMapOf()
    private var scopeCounter: Int = 0

    fun serialize(tree: AccessTree): String =
        serializeNode(tree, indent = 0)

    private fun serializeNode(tree: AccessTree, indent: Int): String {
        val prefix = "  ".repeat(indent)
        return when (tree) {
            is AccessTree.Empty -> "$prefix(empty)"

            is AccessTree.Access -> {
                val vars = tree.vars.joinToString(" ") { serializeArg(it) }
                if (vars.isEmpty()) "$prefix(access)" else "$prefix(access $vars)"
            }

            is AccessTree.Invoke -> {
                val name = symbolName(tree.symbol)
                val args = tree.args.joinToString(" ") { serializeArg(it) }
                if (args.isEmpty()) "$prefix(call $name)" else "$prefix(call $name $args)"
            }

            is AccessTree.Seq -> serializeBranching(tree, "seq", indent)
            is AccessTree.Branch -> serializeBranching(tree, "branch", indent)
            is AccessTree.Repeat -> serializeBranching(tree, "repeat", indent)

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

            is AccessTree.Meta -> {
                val keys = tree.sources.keys.joinToString(" ") { serializeValueSymbol(it) }
                serializeWrapping(tree, "meta $keys", indent)
            }

            is AccessTree.Locals -> {
                val symbols = tree.locals.joinToString(" ") { serializeValueSymbol(it) }
                serializeWrapping(tree, "locals $symbols", indent)
            }
        }
    }

    private fun serializeBranching(tree: AccessTree, tag: String, indent: Int): String {
        val prefix = "  ".repeat(indent)
        val childrenStr = tree.children.joinToString("\n") { serializeNode(it, indent + 1) }
        return "$prefix($tag\n$childrenStr\n$prefix)"
    }

    private fun serializeWrapping(tree: AccessTree, header: String, indent: Int): String {
        val prefix = "  ".repeat(indent)
        val child = tree.children.single()
        val childStr = serializeNode(child, indent + 1)
        return "$prefix($header\n$childStr\n$prefix)"
    }

    private fun scopeName(id: ScopeId): String =
        scopeNames.getOrPut(id) { "scope-${scopeCounter++}" }

    private fun symbolName(symbol: FirCallableSymbol<*>): String =
        symbol.callableId?.callableName?.asString() ?: symbol.name.asString()

    private fun serializeValueSymbol(vs: ValueSymbol): String = when (vs) {
        is ValueSymbol.Value -> vs.symbol.name.asString()
        is ValueSymbol.Receiver -> "<receiver>"
        is ValueSymbol.Property -> {
            val rootStr = vs.root?.let { serializeValueSymbol(it) + "." } ?: ""
            rootStr + vs.symbol.name.asString()
        }
        is ValueSymbol.ClassRef -> vs.symbol.classId.shortClassName.asString()
        is ValueSymbol.ClassThis -> "this@${vs.symbol.classId.shortClassName.asString()}"
    }

    private fun serializeScope(scope: CoroutineScope): String = when (scope) {
        is CoroutineScope.Current -> "current"
        is CoroutineScope.Defined -> scopeName(scope.id)
        is CoroutineScope.Reference -> "param:${serializeValueSymbol(scope.symbol)}"
    }

    private fun serializeContext(ctx: CoroutineContext): String = when (ctx) {
        is CoroutineContext.Current -> "current-context"
        is CoroutineContext.Reference -> serializeValueSymbol(ctx.symbol)
        is CoroutineContext.Unknown -> "unknown-context"
    }

    private fun serializeArg(arg: ArgumentValue): String = when (arg) {
        is ArgumentValue.Reference -> serializeValueSymbol(arg.symbol)
        is ArgumentValue.Scope -> scopeName(arg.scope)
        is ArgumentValue.Tree -> serialize(arg.tree)
        is ArgumentValue.Irrelevant -> "*"
        is ArgumentValue.Unhandled -> "?"
    }
}
