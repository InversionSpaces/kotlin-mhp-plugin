interface Sink {
    fun pass(action: () -> Unit)
}

fun wrapper(sink: Sink, action: () -> Unit) {
    sink.pass(action)
}

fun test(sink: Sink) {
    wrapper(sink) {}
}
