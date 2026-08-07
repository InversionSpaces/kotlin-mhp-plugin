import kotlinx.coroutines.*

suspend fun runTwice(action: suspend CoroutineScope.(MutableList<String>) -> Unit) {
    val list = mutableListOf("a")
    coroutineScope {
        action(<!POSSIBLE_DATA_RACE!>list<!>)
        action(<!POSSIBLE_DATA_RACE!>list<!>)
    }
}

suspend fun test() {
    runTwice { value ->
        launch {
            value.add("item")
        }
    }
}
