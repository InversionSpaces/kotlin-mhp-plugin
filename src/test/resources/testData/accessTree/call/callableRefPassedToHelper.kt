fun process(x: MutableList<String>) {
    x.add("a")
}

fun applyToList(action: (MutableList<String>) -> Unit, list: MutableList<String>) {
    action(list)
}

fun applyTwice(action: (MutableList<String>) -> Unit, list: MutableList<String>) {
    applyToList(action, list)
    applyToList(action, list)
}

fun test(list: MutableList<String>) {
    applyTwice(::process, list)
}
