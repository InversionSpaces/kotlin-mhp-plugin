import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    fun readData() {
        data.first()
    }

    fun writeData() {
        data.add("item")
    }
}

suspend fun test(obj: MyClass) {
    coroutineScope {
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.readData()
        }
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.writeData()
        }
    }
}
