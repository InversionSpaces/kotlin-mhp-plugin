import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class Worker {
    private val dispatcher = Dispatchers.Default.limitedParallelism(1)

    suspend fun start(list: MutableList<String>) {
        coroutineScope {
            while (true) {
                launch(dispatcher) {
                    list.add("value")
                }
            }
        }
    }
}

suspend fun test(list: MutableList<String>) {
    val worker = Worker()
    worker.start(list)
}
