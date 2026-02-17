import kotlinx.coroutines.*

fun CoroutineScope.helper(x: MutableList<String>) {
    launch {
        x.add("a")
    }
    launch {
        x.add("b")
    }
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        helper(list)
        launch {
            list.add("c")
        }
    }
}
