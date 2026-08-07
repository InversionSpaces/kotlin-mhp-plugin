import kotlinx.coroutines.*

suspend fun runTwice(action: suspend CoroutineScope.() -> Unit) {
    coroutineScope {
        action()
        action()
    }
}

suspend fun test() {
    runTwice {
        val list = mutableListOf("a")
        launch {
            list.add("item")
        }
    }
}
