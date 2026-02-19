import kotlinx.coroutines.*

class Inner {
    val items = mutableListOf<String>()
}

class Outer {
    val inner = Inner()

    fun doWork() {
        inner.items.add("item")
    }
}

suspend fun test(obj: Outer) {
    coroutineScope {
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.doWork()
        }
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.doWork()
        }
    }
}
