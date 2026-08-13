import kotlinx.coroutines.*

fun invokeBlock(block: () -> Unit) {
    block()
}

fun <T : () -> Unit> forward(block: T) {
    invokeBlock(block)
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            forward {
                <!POSSIBLE_DATA_RACE!>list<!>.add("forwarded")
            }
        }
        launch {
            <!POSSIBLE_DATA_RACE!>list<!>.add("parallel")
        }
    }
}
