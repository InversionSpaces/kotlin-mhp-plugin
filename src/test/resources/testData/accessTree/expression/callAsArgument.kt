fun producer(list: MutableList<String>): String {
    list.add("a")
    return "result"
}

fun consumer(value: String, list: MutableList<String>) {
    list.add(value)
}

fun test(list: MutableList<String>) {
    consumer(producer(list), list)
}
