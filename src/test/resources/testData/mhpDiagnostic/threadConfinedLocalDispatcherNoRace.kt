import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        val dispatcher = Dispatchers.Default.limitedParallelism(1)
        launch(dispatcher) {
            list.add("first")
        }
        launch(dispatcher) {
            list.add("second")
        }
    }
}
