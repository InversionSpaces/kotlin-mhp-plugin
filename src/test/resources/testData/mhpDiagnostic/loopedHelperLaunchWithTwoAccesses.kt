import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

fun CoroutineScope.helperWithTwoAccesses(
    first: MutableList<String>,
    second: MutableList<String>,
) {
    launch {
        first.add("first")
        second.add("second")
    }
}

suspend fun test(
    first: MutableList<String>,
    second: MutableList<String>,
) {
    coroutineScope {
        while (true) {
            helperWithTwoAccesses(<!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>first<!>, <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>second<!>)
        }
    }
}
