import kotlinx.coroutines.*

suspend fun test(actions: List<(MutableList<String>) -> Unit>, list: MutableList<String>) {
    coroutineScope {
        launch {
            actions.map { it(<!POSSIBLE_DATA_RACE!>list<!>) }
        }
        launch {
            actions.map { it(<!POSSIBLE_DATA_RACE!>list<!>) }
        }
    }
}
