package org.jetbrains.kotlin.mhp

fun <T, R : Any> Collection<T>.mapNotNullToSet(transform: (T) -> R?): Set<R> =
    if (isEmpty()) emptySet() else mapNotNullTo(mutableSetOf(), transform)
