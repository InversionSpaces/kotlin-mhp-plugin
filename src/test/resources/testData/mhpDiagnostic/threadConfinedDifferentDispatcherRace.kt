import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch(Dispatchers.Main) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("first")
        }
        launch(Dispatchers.Default) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("second")
        }
    }
}
