import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun CoroutineScope.runTask(action: suspend CoroutineScope.(CoroutineDispatcher) -> Unit) {
    action(Dispatchers.Default.limitedParallelism(1))
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        while (true) {
            runTask { dispatcher ->
                launch(dispatcher) {
                    <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>.add("value")
                }
            }
        }
    }
}
