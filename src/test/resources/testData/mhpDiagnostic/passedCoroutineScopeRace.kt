import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

fun start(scope: CoroutineScope, list: MutableList<String>) {
    scope.launch {
        <!POSSIBLE_DATA_RACE!>list<!>.add("first")
    }
    scope.launch {
        <!POSSIBLE_DATA_RACE!>list<!>.add("second")
    }
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        start(this, list)
    }
}
