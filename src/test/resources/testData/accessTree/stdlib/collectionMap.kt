import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.map { item ->
            launch {
                list.add(item)
            }
        }
    }
}
