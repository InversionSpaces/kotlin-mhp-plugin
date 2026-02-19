import kotlinx.coroutines.*

class MyClass {
    val action: (MutableList<String>) -> Unit = { it.add("item") }

    fun doWork(list: MutableList<String>) {
        action(list)
    }
}

suspend fun test(obj: MyClass, list: MutableList<String>) {
    coroutineScope {
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.doWork(<!POSSIBLE_DATA_RACE!>list<!>)
        }
        launch {
            <!POSSIBLE_DATA_RACE!>obj<!>.doWork(<!POSSIBLE_DATA_RACE!>list<!>)
        }
    }
}
