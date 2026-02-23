fun helper(x: MutableList<String>) {
    x.add("a")
}

fun invoker(action: (MutableList<String>) -> Unit, list: MutableList<String>) {
    action(list)
}

fun test(list: MutableList<String>) {
    invoker(::helper, list)
}
