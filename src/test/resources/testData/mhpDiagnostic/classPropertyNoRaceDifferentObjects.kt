import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    fun doWork() {
        data.add("item")
    }
}

suspend fun test(a: MyClass, b: MyClass) {
    coroutineScope {
        launch {
            a.doWork()
        }
        launch {
            b.doWork()
        }
    }
}
