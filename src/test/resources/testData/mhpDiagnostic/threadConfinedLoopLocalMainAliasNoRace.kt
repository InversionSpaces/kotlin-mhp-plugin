import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        while (true) {
            val dispatcher = Dispatchers.Main
            launch(dispatcher) {
                list.add("value")
            }
        }
    }
}
