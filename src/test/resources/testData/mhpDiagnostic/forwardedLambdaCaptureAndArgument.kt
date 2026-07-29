import kotlinx.coroutines.*

fun invokeWithValue(
    value: MutableList<String>,
    block: (MutableList<String>) -> Unit,
) {
    block(value)
}

fun forwardValue(
    value: MutableList<String>,
    block: (MutableList<String>) -> Unit,
) {
    invokeWithValue(value, block)
}

suspend fun test(
    captured: MutableList<String>,
    argument: MutableList<String>,
) {
    coroutineScope {
        launch {
            forwardValue(<!POSSIBLE_DATA_RACE!>argument<!>) { parameter ->
                <!POSSIBLE_DATA_RACE!>captured<!>.add("first")
                parameter.add("first")
            }
        }
        launch {
            <!POSSIBLE_DATA_RACE!>captured<!>.add("second")
            <!POSSIBLE_DATA_RACE!>argument<!>.add("second")
        }
    }
}
