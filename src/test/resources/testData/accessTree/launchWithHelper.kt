import kotlinx.coroutines.*

fun modify(x: MutableList<String>) {
    x.add("modified")
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            modify(list)
        }
    }
}
