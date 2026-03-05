import kotlinx.coroutines.*

class MyClass {
    val own = mutableListOf<String>()

    suspend fun process(other: MutableList<String>) {
        coroutineScope {
            launch {
                <!POSSIBLE_DATA_RACE!>own<!>.add("a")
                <!POSSIBLE_DATA_RACE!>other<!>.add("x")
            }
            launch {
                <!POSSIBLE_DATA_RACE!>own<!>.add("b")
                <!POSSIBLE_DATA_RACE!>other<!>.add("y")
            }
        }
    }
}

suspend fun test(obj: MyClass, list: MutableList<String>) {
    obj.process(list)
}
