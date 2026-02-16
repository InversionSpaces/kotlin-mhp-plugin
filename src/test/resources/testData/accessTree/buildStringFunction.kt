import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        buildString {
            launch {
                list.add("a")
            }
            launch {
                list.add("b")
            }
        }
    }
}
