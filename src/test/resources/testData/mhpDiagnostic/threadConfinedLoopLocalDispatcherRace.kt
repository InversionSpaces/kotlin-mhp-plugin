import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        while (true) {
            val dispatcher = Dispatchers.Default.limitedParallelism(1)
            launch(dispatcher) {
                <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>.add("value")
            }
        }
    }
}
