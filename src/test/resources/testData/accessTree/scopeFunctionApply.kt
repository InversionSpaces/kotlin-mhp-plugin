import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.apply {
            launch {
                add("a")
            }
            launch {
                add("b")
            }
        }
    }
}
