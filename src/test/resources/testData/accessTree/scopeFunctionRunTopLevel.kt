import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        run {
            launch {
                list.add("a")
            }
            launch {
                list.add("b")
            }
        }
    }
}
