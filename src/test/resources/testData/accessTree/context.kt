import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        withContext(Dispatchers.Default) {
            list.add("a")
        }
    }
}
