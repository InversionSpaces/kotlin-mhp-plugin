package org.jetbrains.kotlin.mhp.handlers

import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import java.util.IdentityHashMap

class TreeArgumentCollector private constructor() : AccessTree.Visitor<Unit, Unit>() {
    private val numbers = IdentityHashMap<ArgumentValue.Tree, Int>()
    private val mutableTreeArguments = mutableListOf<ArgumentValue.Tree>()

    val treeArguments: List<ArgumentValue.Tree>
        get() = mutableTreeArguments

    fun numberOf(treeArgument: ArgumentValue.Tree): Int =
        requireNotNull(numbers[treeArgument]) {
            "Tree argument was not collected"
        }

    override fun visitEmpty(data: Unit) {}

    override fun visitAccess(
        access: AccessTree.Access,
        data: Unit,
    ) {
        collectArguments(access.vars)
    }

    override fun visitBranch(
        branch: AccessTree.Branch,
        data: Unit,
    ) {
        visitChildren(branch)
    }

    override fun visitCall(
        call: AccessTree.Call,
        data: Unit,
    ) {
        collectArguments(call.arguments.values())
    }

    override fun visitContext(
        context: AccessTree.Context,
        data: Unit,
    ) {
        visit(context.child, Unit)
    }

    override fun visitInvoke(
        invoke: AccessTree.Invoke,
        data: Unit,
    ) {
        collectArguments(invoke.args)
    }

    override fun visitLaunch(
        launch: AccessTree.Launch,
        data: Unit,
    ) {
        visit(launch.child, Unit)
    }

    override fun visitInlined(
        inlined: AccessTree.Meta.Inlined,
        data: Unit,
    ) {
        visit(inlined.child, Unit)
    }

    override fun visitLocals(
        locals: AccessTree.Meta.Locals,
        data: Unit,
    ) {
        visit(locals.child, Unit)
    }

    override fun visitSources(
        sources: AccessTree.Meta.Sources,
        data: Unit,
    ) {
        visit(sources.child, Unit)
    }

    override fun visitRepeat(
        repeat: AccessTree.Repeat,
        data: Unit,
    ) {
        visit(repeat.child, Unit)
    }

    override fun visitScope(
        scope: AccessTree.Scope,
        data: Unit,
    ) {
        visit(scope.child, Unit)
    }

    override fun visitSeq(
        seq: AccessTree.Seq,
        data: Unit,
    ) {
        visitChildren(seq)
    }

    private fun visitChildren(tree: AccessTree) {
        tree.children.forEach { visit(it, Unit) }
    }

    private fun collectArguments(arguments: Iterable<ArgumentValue>) {
        arguments.filterIsInstance<ArgumentValue.Tree>().forEach(::collectArgument)
    }

    private fun collectArgument(treeArgument: ArgumentValue.Tree) {
        if (numbers.containsKey(treeArgument)) return

        numbers[treeArgument] = mutableTreeArguments.size
        mutableTreeArguments.add(treeArgument)
    }

    companion object {
        fun collect(trees: Iterable<AccessTree>): TreeArgumentCollector {
            val collector = TreeArgumentCollector()
            trees.forEach { collector.visit(it, Unit) }

            var index = 0
            while (index < collector.mutableTreeArguments.size) {
                collector.visit(collector.mutableTreeArguments[index].tree, Unit)
                index++
            }

            return collector
        }
    }
}
