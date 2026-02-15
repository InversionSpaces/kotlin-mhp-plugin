import kotlinx.coroutines.*

suspend fun test(x: MutableList<String>, y: MutableList<String>) {
    coroutineScope {
        launch {
            x.add("a")
        }
        launch {
            y.add("b")
        }
    }
}

/* GENERATED_FIR_TAGS: functionDeclaration, suspend */
