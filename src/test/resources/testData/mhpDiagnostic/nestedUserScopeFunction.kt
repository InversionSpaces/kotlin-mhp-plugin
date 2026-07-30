import kotlinx.coroutines.*

fun use(block: () -> Unit) {
    block()
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            use {
                use {
                    <!POSSIBLE_DATA_RACE!>list<!>.add("nested")
                }
            }
        }
        <!POSSIBLE_DATA_RACE!>list<!>.add("parallel")
    }
}
