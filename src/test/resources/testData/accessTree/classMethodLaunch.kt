import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    fun CoroutineScope.doWork() {
        launch {
            data.add("item")
        }
    }
}

suspend fun test(obj: MyClass) {
    with(obj) {
        coroutineScope {
            doWork()
            doWork()
        }
    }
}
