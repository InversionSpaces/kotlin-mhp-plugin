import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.run {
            launch {
                add("a")
            }
            launch {
                add("b")
            }
        }
    }
}
