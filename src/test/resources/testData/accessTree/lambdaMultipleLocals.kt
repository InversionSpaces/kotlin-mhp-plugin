import kotlinx.coroutines.*

suspend fun test() {
    coroutineScope {
        val a = mutableListOf<String>()
        val b = mutableListOf<String>()
        launch {
            a.add("x")
        }
        launch {
            b.add("y")
        }
    }
}
