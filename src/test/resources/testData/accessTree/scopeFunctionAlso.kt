import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.also { l ->
            launch {
                l.add("a")
            }
            launch {
                l.add("b")
            }
        }
    }
}
