import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    var message = "test"
    coroutineScope {
        repeat(10) {
            launch {
                <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>message = "a"<!>
            }
        }
    }
}
