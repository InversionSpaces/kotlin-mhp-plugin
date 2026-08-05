import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        while (true) {
            launch(Dispatchers.Default.limitedParallelism(1)) {
                <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>.add("value")
            }
        }
    }
}
