fun helper(x: MutableList<String>, action: (MutableList<String>, MutableList<String>) -> Unit) {
    val local = mutableListOf<String>()
    action(x, local)
}

fun test(list: MutableList<String>) {
    helper(list) { a, b ->
        a.add("from param")
        b.add("from local")
    }
}
