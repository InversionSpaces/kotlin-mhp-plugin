import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.flatMap { item ->
            launch {
                list.add(item)
            }
            listOf(item)
        }
    }
}
