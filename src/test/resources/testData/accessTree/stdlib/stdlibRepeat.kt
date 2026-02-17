import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        repeat(10) {
            launch {
                list.add("a")
            }
        }
    }
}
