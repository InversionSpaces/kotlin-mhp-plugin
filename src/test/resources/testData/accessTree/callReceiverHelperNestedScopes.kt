import kotlinx.coroutines.*

fun CoroutineScope.helper(x: MutableList<String>) {
    launch {
        x.add("from helper")
    }
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        helper(list)
        coroutineScope {
            helper(list)
        }
    }
}
