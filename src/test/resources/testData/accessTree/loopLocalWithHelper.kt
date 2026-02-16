import kotlinx.coroutines.*

fun CoroutineScope.helper(x: MutableList<String>) {
    launch {
        x.add("a")
    }
}

suspend fun test() {
    coroutineScope {
        for (i in 0..10) {
            val list = mutableListOf<String>()
            helper(list)
        }
    }
}
