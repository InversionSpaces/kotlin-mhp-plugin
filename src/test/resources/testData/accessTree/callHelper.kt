fun helper(x: MutableList<String>) {
    x.add("a")
}

fun test(list: MutableList<String>) {
    helper(list)
}
