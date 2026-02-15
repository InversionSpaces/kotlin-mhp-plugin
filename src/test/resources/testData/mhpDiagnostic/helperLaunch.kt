import kotlinx.coroutines.*

fun CoroutineScope.helper(x: MutableList<String>) {
    launch {
        x.add("a")
    }
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        helper(<!POSSIBLE_DATA_RACE!>list<!>)
        launch {
            <!POSSIBLE_DATA_RACE!>list<!>.add("c")
        }
    }
}

/* GENERATED_FIR_TAGS: funWithExtensionReceiver, functionDeclaration, suspend */
