package org.jetbrains.kotlin.mhp.models

fun AccessTree?.orEmpty(): AccessTree = this ?: AccessTree.Empty
