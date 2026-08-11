package org.jetbrains.kotlin.mhp

fun <T, R> Iterable<T>.mapToSet(transform: (T) -> R): Set<R> =
    mapTo(mutableSetOf(), transform)

fun <T, R> Array<out T>.mapToSet(transform: (T) -> R): Set<R> =
    mapTo(mutableSetOf(), transform)

fun <T> Iterable<T>.filterToSet(predicate: (T) -> Boolean): Set<T> =
    filterTo(mutableSetOf(), predicate)

fun <T> Iterable<T>.filterNotToSet(predicate: (T) -> Boolean): Set<T> =
    filterNotTo(mutableSetOf(), predicate)

fun <T, R> Iterable<T>.flatMapToSet(transform: (T) -> Iterable<R>): Set<R> =
    flatMapTo(mutableSetOf(), transform)

fun <T, R : Any> Iterable<T>.mapNotNullToSet(transform: (T) -> R?): Set<R> =
    if (none()) emptySet() else mapNotNullTo(mutableSetOf(), transform)
