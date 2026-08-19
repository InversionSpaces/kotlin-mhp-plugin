import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

fun CoroutineScope.helper(value: MutableList<String>) {
    launch {
        value.add("value")
    }
}

suspend fun test(value: MutableList<String>) {
    coroutineScope {
        while (true) {
            helper(<!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>value<!>)
        }
    }
}
