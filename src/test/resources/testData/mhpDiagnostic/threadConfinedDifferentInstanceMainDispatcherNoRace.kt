import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class Worker {
    private val dispatcher = Dispatchers.Main

    suspend fun start(other: Worker, list: MutableList<String>) {
        coroutineScope {
            launch(dispatcher) {
                list.add("first")
            }
            launch(other.dispatcher) {
                list.add("second")
            }
        }
    }
}

suspend fun test(list: MutableList<String>) {
    val first = Worker()
    val second = Worker()
    first.start(second, list)
}
