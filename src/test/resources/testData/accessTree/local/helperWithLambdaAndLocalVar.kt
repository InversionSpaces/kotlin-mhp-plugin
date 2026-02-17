fun helper(x: MutableList<String>, action: (MutableList<String>) -> Unit) {
    val local = mutableListOf<String>()
    action(x)
    local.add("b")
}

fun test(list: MutableList<String>) {
    helper(list) { it.add("a") }
}
