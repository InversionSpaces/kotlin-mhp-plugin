fun helper(x: MutableList<String>) {
    x.add("a")
}

fun test(list: MutableList<String>) {
    listOf(list).forEach(::helper)
}
