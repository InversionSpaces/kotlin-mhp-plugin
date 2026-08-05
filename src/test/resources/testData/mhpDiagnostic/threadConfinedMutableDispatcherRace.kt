import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class Worker {
    var dispatcher: CoroutineDispatcher = Dispatchers.Main
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        val worker = Worker()
        launch(worker.dispatcher) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("first")
        }
        launch(worker.dispatcher) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("second")
        }
    }
}
