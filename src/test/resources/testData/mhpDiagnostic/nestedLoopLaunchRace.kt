import kotlinx.coroutines.*

fun CoroutineScope.processItems(x: MutableList<String>) {
    while (true) {
        launch {
            <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>x<!>.add("a")
        }
        <!POSSIBLE_DATA_RACE!>x<!>.add("b")
    }
}

suspend fun test(x: MutableList<String>) {
    coroutineScope {
        while (true) {
            processItems(<!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>x<!>)
        }
    }
}
