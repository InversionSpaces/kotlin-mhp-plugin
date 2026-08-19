val MutableList<String>.computed: Int
    get() = size

fun consume(value: Any) = Unit

fun test(list: MutableList<String>) {
    consume(list.computed)
}
