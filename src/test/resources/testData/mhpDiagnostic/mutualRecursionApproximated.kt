import kotlinx.coroutines.*

fun first(list: MutableList<String>) {
    second(list)
    list.add("mutual")
}

fun second(list: MutableList<String>) {
    first(list)
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            first(<!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>)
        }
        <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>.add("parallel")
    }
}
