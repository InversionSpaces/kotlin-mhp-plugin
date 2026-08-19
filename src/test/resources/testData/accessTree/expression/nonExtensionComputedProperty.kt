class Box(
    private val stored: Int,
) {
    val computed: Int
        get() = stored
}

fun consume(value: Any) = Unit

fun test(box: Box) {
    consume(box.computed)
}
