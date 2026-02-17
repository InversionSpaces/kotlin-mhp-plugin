import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    val lock = Any()
    coroutineScope {
        launch {
            synchronized(lock) {
                list.add("a")
            }
        }
        launch {
            synchronized(lock) {
                list.add("b")
            }
        }
    }
}
