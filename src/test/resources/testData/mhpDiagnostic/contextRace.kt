import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            withContext(Dispatchers.Default) {
                launch {
                    <!POSSIBLE_DATA_RACE!>list<!>.add("a")
                }
            }
        }
        launch {
            <!POSSIBLE_DATA_RACE!>list<!>.add("b")
        }
    }
}

/* GENERATED_FIR_TAGS: functionDeclaration, suspend */
