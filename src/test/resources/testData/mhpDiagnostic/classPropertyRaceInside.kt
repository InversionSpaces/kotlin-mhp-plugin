import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    suspend fun doWork() {
        coroutineScope {
            launch {
                <!POSSIBLE_DATA_RACE!>data<!>.add("a")
            }
            launch {
                <!POSSIBLE_DATA_RACE!>data<!>.add("b")
            }
        }
    }
}

suspend fun test(obj: MyClass) {
    // TODO: Fix duplicated data-race
    <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>obj<!>.doWork()
}
