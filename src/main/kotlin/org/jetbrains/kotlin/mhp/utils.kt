package org.jetbrains.kotlin.mhp

fun <T, R> Iterable<T>.mapToSet(transform: (T) -> R): Set<R> = mapTo(mutableSetOf(), transform)

fun <T, R> Array<out T>.mapToSet(transform: (T) -> R): Set<R> = mapTo(mutableSetOf(), transform)

fun <T, R : Any> Iterable<T>.mapNotNullToSet(transform: (T) -> R?): Set<R> =
    if (none()) emptySet() else mapNotNullTo(mutableSetOf(), transform)

fun <K, V> ((K) -> V).memoized(): (K) -> V {
    val cache = mutableMapOf<K, V>()
    return { key ->
        if (cache.containsKey(key)) {
            cache.getValue(key)
        } else {
            invoke(key).also { cache[key] = it }
        }
    }
}

inline fun <K, V : Any> Map<K, V>.unionWith(
    other: Map<K, V>,
    crossinline unionValues: (V, V) -> V,
): Map<K, V> {
    if (isEmpty()) return other
    if (other.isEmpty()) return this

    return buildMap(size + other.size) {
        putAll(this@unionWith)
        for ((key, value) in other) {
            compute(key) { _, existing -> existing?.let { unionValues(it, value) } ?: value }
        }
    }
}
