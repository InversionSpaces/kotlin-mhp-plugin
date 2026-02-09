package org.example.mhp.models

fun AccessTree?.orEmpty(): AccessTree = this ?: AccessTree.Empty
