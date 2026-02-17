import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.filter { item ->
            launch {
                list.add(item)
            }
            true
        }
    }
}
