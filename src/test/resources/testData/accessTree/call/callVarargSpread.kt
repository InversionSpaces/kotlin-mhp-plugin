fun helper(vararg items: MutableList<String>) {
    items.forEach { it.add("a") }
}

fun test(lists: Array<MutableList<String>>) {
    helper(*lists)
}
