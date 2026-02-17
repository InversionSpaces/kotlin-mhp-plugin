import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    suspend fun doWork() {
        coroutineScope {
            launch {
                data.add("item")
            }
        }
    }
}

suspend fun test(a: MyClass, b: MyClass) {
    a.doWork()
    b.doWork()
}
