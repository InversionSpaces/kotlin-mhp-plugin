import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    val local = mutableListOf<String>()
    coroutineScope {
        launch { list.add("a") }
        launch { local.add("b") }
    }
}
