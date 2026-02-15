fun helper(x: MutableList<String>, action: (MutableList<String>) -> Unit) {
    action(x)
}

fun test(list: MutableList<String>) {
    val local = mutableListOf<String>()
    helper(local) { it.add("a") }
    helper(list) { it.add("b") }
}
