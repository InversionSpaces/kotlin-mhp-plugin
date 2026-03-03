// MODULE: lib
// FILE: helper.kt
import kotlinx.coroutines.*

fun CoroutineScope.helper(x: MutableList<String>) {
    launch {
        x.add("a")
    }
}

// MODULE: main(lib)
// FILE: main.kt
import kotlinx.coroutines.*

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        helper(<!POSSIBLE_DATA_RACE!>list<!>)
        launch {
            <!POSSIBLE_DATA_RACE!>list<!>.add("c")
        }
    }
}
