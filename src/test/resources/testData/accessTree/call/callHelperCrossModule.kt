// MODULE: lib
// FILE: helper.kt
import kotlinx.coroutines.*

fun CoroutineScope.helper(x: MutableList<String>) {
    launch {
        x.add("a")
    }
    launch {
        x.add("b")
    }
}

// MODULE: main(lib)
// FILE: main.kt
import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        helper(list)
        launch {
            list.add("c")
        }
    }
}
