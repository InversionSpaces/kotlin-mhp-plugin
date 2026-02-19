import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    fun doWork() {
        data.add("item")
    }
}

suspend fun test(obj: MyClass) {
    coroutineScope {
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.doWork()
        }
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.doWork()
        }
    }
}
