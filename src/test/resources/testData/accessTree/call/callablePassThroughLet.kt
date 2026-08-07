interface Sink {
    fun pass(action: () -> Unit)
}

fun wrapper(sink: Sink, action: () -> Unit) {
    action.let { sink.pass(it) }
}

fun test(sink: Sink) {
    wrapper(sink) {}
}
