import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        with(list) {
            launch {
                add("a")
            }
            launch {
                add("b")
            }
        }
    }
}
