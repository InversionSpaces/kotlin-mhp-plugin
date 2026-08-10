fun withLocal(
    list: MutableList<String>,
    action: ((MutableList<String>) -> Unit, MutableList<String>) -> Unit,
) {
    val local: (MutableList<String>) -> Unit by Delegates.notNull()

    action(local, list)
}

fun test(list: MutableList<String>) {
    withLocal(list) { a, l ->
        a(l)
    }
}
