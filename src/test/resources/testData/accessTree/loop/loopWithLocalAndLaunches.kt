import kotlinx.coroutines.*

suspend fun test() {
    coroutineScope {
        for (i in 0..10) {
            val list = mutableListOf<String>()
            launch {
                list.add("a")
            }
            launch {
                list.add("b")
            }
        }
    }
}
