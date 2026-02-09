import kotlinx.coroutines.*

suspend fun test(x: MutableList<String>, y: MutableList<String>) {
    coroutineScope {
        if (true) {
            launch {
                x.add("a")
            }
        } else {
            withContext(Dispatchers.Default) {
                y.add("b")
            }
        }
    }
}
