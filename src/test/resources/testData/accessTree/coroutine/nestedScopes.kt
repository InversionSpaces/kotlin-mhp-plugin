import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        list.add("outer")
        coroutineScope {
            list.add("inner")
        }
    }
}
