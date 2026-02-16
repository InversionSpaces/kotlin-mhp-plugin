import kotlinx.coroutines.*

suspend fun test() {
    coroutineScope {
        val shared = mutableListOf<String>()
        for (i in 0..10) {
            launch {
                shared.add("a")
            }
        }
    }
}
