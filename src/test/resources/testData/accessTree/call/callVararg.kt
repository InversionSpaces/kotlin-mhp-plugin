fun helper(vararg items: MutableList<String>) {
    items.forEach { it.add("a") }
}

fun test(list1: MutableList<String>, list2: MutableList<String>) {
    helper(list1, list2)
}
