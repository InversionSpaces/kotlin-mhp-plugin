import kotlinx.coroutines.*

suspend fun CoroutineScope.test(list: MutableList<String>) {
    coroutineScope {
        launch {
            list.add("a")
        }
    }
}
