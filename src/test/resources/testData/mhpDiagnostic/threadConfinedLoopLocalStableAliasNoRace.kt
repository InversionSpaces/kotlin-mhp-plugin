import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val stableDispatcher = Dispatchers.Default.limitedParallelism(1)

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        while (true) {
            val localAlias = stableDispatcher
            launch(localAlias) {
                list.add("value")
            }
        }
    }
}
