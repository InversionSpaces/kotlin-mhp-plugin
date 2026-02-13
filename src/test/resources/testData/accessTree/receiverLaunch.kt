import kotlinx.coroutines.*

fun CoroutineScope.test(list: MutableList<String>) {
    launch {
        list.add("a")
    }
}
