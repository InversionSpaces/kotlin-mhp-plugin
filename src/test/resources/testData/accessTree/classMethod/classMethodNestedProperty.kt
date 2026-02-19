import kotlinx.coroutines.*

class Inner {
    val items = mutableListOf<String>()
}

class Outer {
    val inner = Inner()

    suspend fun doWork() {
        coroutineScope {
            launch {
                inner.items.add("item")
            }
        }
    }
}

suspend fun test(obj: Outer) {
    obj.doWork()
}
