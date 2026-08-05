import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class Worker {
    private val dispatcher = Dispatchers.Default.limitedParallelism(1)

    suspend fun start(list: MutableList<String>) {
        coroutineScope {
            launch(dispatcher) {
                list.add("first")
            }
            launch(dispatcher) {
                list.add("second")
            }
        }
    }
}

suspend fun test(list: MutableList<String>) {
    val worker = Worker()
    worker.start(list)
}
