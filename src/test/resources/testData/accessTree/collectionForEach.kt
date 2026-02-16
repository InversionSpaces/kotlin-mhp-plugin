import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.forEach { item ->
            launch {
                list.add(item)
            }
        }
    }
}
