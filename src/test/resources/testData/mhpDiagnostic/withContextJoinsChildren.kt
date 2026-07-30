import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    withContext(Dispatchers.Default) {
        launch {
            list.add("context")
        }
    }
    list.add("after")
}
