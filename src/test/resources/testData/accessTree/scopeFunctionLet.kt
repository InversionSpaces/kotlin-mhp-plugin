import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.let { l ->
            launch {
                l.add("a")
            }
            launch {
                l.add("b")
            }
        }
    }
}
