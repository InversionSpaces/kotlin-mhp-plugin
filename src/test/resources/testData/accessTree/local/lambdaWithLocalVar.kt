fun higherOrder(action: () -> Unit) {
    action()
}

fun test(list: MutableList<String>) {
    higherOrder {
        val local = mutableListOf<String>()
        list.add("a")
        local.add("b")
    }
}
