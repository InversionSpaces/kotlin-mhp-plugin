import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        val dispatcher = Dispatchers.Default.limitedParallelism(2)
        launch(dispatcher) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("first")
        }
        launch(dispatcher) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("second")
        }
    }
}
