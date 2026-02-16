import kotlinx.coroutines.*

suspend fun test() {
    coroutineScope {
        coroutineScope {
            val list = mutableListOf<String>()
            launch {
                <!POSSIBLE_DATA_RACE!>list<!>.add("a")
            }
            launch {
                <!POSSIBLE_DATA_RACE!>list<!>.add("b")
            }
        }
    }
}
