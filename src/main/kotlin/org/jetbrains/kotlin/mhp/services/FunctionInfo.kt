package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.mhp.models.AccessTree

class FunctionInfo(
    val tree: AccessTree,
) {
    companion object {
        fun from(tree: AccessTree): FunctionInfo = FunctionInfo(tree)
    }
}
