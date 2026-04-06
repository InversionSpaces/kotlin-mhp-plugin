fun helper(x: MutableList<String>, y: String = "helper") {
    x.add(y)
}

fun invoker(action: (MutableList<String>) -> Unit, list: MutableList<String>) {
    action(list)
}

fun test(list: MutableList<String>) {
    invoker(::helper, list)
}
