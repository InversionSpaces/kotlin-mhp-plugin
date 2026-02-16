import kotlinx.coroutines.*

suspend fun test(x: Int) {
    coroutineScope {
        if (x > 0) {
            val a = mutableListOf<String>()
            launch { a.add("x") }
            launch { a.add("y") }
        } else {
            val b = mutableListOf<String>()
            launch { b.add("x") }
        }
    }
}
