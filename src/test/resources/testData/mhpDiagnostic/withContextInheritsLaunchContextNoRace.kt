import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            launch {
                list.add("first")
            }
            launch {
                list.add("second")
            }
        }
    }
}
