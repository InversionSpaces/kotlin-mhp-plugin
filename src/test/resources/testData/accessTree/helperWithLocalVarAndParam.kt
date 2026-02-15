import kotlinx.coroutines.*

fun helper(x: MutableList<String>) {
    val local = mutableListOf<String>()
    x.add("a")
    local.add("b")
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch { helper(list) }
    }
}
