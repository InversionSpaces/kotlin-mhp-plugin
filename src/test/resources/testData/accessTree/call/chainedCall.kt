fun List<String>.process(extra: MutableList<String>): List<String> {
    extra.add("processed")
    return this
}

fun makeList(a: MutableList<String>, b: MutableList<String>): List<String> {
    a.add("x")
    b.add("y")
    return listOf("item")
}

fun test(a: MutableList<String>, b: MutableList<String>, extra: MutableList<String>) {
    makeList(a, b).process(extra).forEach { println(it) }
}
