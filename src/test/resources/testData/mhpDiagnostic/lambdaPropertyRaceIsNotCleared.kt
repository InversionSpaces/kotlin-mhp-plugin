import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

val shared = mutableListOf<String>()

suspend fun runAction(action: suspend () -> Unit) {
    coroutineScope {
        launch {
            <!POSSIBLE_DATA_RACE!>shared<!>.add("helper")
        }
        launch {
            action()
        }
    }
}

suspend fun test() {
    runAction {
        <!POSSIBLE_DATA_RACE!>shared<!>.add("lambda")
    }
}
