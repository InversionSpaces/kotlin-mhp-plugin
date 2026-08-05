import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val dispatcher = Dispatchers.Default.limitedParallelism(1)

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        while (true) {
            launch(dispatcher) {
                list.add("value")
            }
        }
    }
}
