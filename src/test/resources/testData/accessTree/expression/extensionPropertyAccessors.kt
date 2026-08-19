var MutableList<String>.counter: Int
    get() {
        add("get")
        return size
    }
    set(newValue) {
        add(newValue.toString())
    }

fun consume(value: Any) = Unit

fun test(list: MutableList<String>) {
    consume(list.counter)
    list.counter = 1
    list.counter++
}
