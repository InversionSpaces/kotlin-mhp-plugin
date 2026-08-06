import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            <!POSSIBLE_DATA_RACE!>list<!>.add("value")
        }
        while (<!POSSIBLE_DATA_RACE!>list<!>.isEmpty()) {
            break
        }
    }
}
