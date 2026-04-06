fun withLocal(
    action: ((MutableList<String>) -> Unit, MutableList<String>) -> Unit,
    list: MutableList<String>
) {
    val local: (MutableList<String>) -> Unit by Delegates.notNull()

    action(local, list)
}

fun test(list: MutableList<String>) {
    withLocal(action = { a, l ->
        a(l)
    }, list)
}
