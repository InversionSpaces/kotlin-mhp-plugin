import kotlinx.coroutines.*

suspend fun helper(list: MutableList<String>) {
    coroutineScope {
        launch {
            list.add("a")
        }
    }
}

suspend fun test(list: MutableList<String>) {
    var x: Unit = Unit
    x = helper(list)
}
