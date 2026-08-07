import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun runAction(
    value: MutableList<String>,
    action: suspend (MutableList<String>) -> Unit,
) {
    coroutineScope {
        launch {
            <!POSSIBLE_DATA_RACE!>value<!>.add("helper")
        }
        launch {
            action(<!POSSIBLE_DATA_RACE!>value<!>)
        }
    }
}

suspend fun test(list: MutableList<String>) {
    runAction(list) { value ->
        value.add("lambda")
    }
}
