import kotlinx.coroutines.*

fun CoroutineScope.helper() {
    val list = mutableListOf<String>()
    launch {
        list.add("a")
    }
}

suspend fun test() {
    coroutineScope {
        helper()
        helper()
    }
}
