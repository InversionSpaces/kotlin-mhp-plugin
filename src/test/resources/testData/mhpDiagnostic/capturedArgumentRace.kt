import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun act(
    list: MutableList<String>,
    action: suspend () -> Unit,
) {
    coroutineScope {
        launch {
            list.add("a")
        }
        launch {
            action()
        }
    }
}

suspend fun test(list: MutableList<String>) {
    act(<!POSSIBLE_DATA_RACE!>list<!>) {
        <!POSSIBLE_DATA_RACE!>list<!>.add("b")
    }
}
