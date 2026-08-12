import kotlinx.coroutines.*

fun recurse(
    value: Int,
    list: MutableList<String>,
) {
    if (value > 0) {
        recurse(value - 1, list)
    }
    list.add("recursive")
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            recurse(1, <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>)
        }
        <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>.add("parallel")
    }
}
