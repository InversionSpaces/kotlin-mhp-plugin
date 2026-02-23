import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        try {
            launch {
                list.add("a")
            }
        } catch (e: Exception) {
            launch {
                list.add("b")
            }
        }
    }
}
