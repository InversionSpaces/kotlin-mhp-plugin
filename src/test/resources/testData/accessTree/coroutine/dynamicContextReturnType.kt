import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

fun dispatcher(): CoroutineDispatcher = Dispatchers.Default

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch(dispatcher()) {
            list.add("value")
        }
    }
}
