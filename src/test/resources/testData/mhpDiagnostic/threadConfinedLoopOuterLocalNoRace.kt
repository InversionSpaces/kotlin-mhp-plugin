import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        val dispatcher = Dispatchers.Default.limitedParallelism(1)
        while (true) {
            launch(dispatcher) {
                list.add("value")
            }
        }
    }
}
