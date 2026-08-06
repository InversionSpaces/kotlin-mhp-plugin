import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        async {
            <!POSSIBLE_DATA_RACE!>list<!>.add("a")
        }
        async {
            <!POSSIBLE_DATA_RACE!>list<!>.add("b")
        }
    }
}

/* GENERATED_FIR_TAGS: functionDeclaration, suspend */
