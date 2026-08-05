import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

fun invokeWithValues(
    first: MutableList<String>,
    second: MutableList<String>,
    block: (MutableList<String>, MutableList<String>) -> Unit,
) {
    block(first, second)
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        invokeWithValues(list, <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>) { first, second ->
            launch {
                first.add("first")
            }
            launch {
                second.add("second")
            }
        }
    }
}
