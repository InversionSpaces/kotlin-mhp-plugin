import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class Worker {
    private val dispatcher = Dispatchers.Main

    suspend fun start(list: MutableList<String>) {
        coroutineScope {
            launch(dispatcher) {
                list.add("first")
            }
            launch(Dispatchers.Main.immediate) {
                list.add("second")
            }
        }
    }
}

suspend fun test(list: MutableList<String>) {
    val worker = Worker()
    worker.start(list)
}
