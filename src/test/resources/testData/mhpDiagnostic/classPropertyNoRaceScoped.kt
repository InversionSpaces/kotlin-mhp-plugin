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

suspend fun test(obj: MyClass) {
    obj.doWork()
    obj.doWork()
}
