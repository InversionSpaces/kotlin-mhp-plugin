import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun invokeWithValue(
    value: MutableList<String>,
    block: suspend (MutableList<String>) -> Unit,
) {
    block(value)
}

suspend fun test(list: MutableList<String>) {
    invokeWithValue(<!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>) { value ->
        coroutineScope {
            launch {
                value.add("first")
            }
            launch {
                value.add("second")
            }
        }
    }
}
