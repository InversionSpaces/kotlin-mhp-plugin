import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class Worker {
    private val dispatcher = Dispatchers.Default.limitedParallelism(1)

    suspend fun start(other: Worker, list: MutableList<String>) {
        coroutineScope {
            launch(dispatcher) {
                <!POSSIBLE_DATA_RACE!>list<!>.add("first")
            }
            launch(other.dispatcher) {
                <!POSSIBLE_DATA_RACE!>list<!>.add("second")
            }
        }
    }
}

suspend fun test(list: MutableList<String>) {
    val first = Worker()
    val second = Worker()
    // TODO: Fix duplicated data-race
    first.start(second, <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>)
}
