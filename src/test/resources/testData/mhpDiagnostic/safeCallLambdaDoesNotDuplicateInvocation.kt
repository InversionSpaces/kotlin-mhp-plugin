import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun invokeSafely(action: (suspend () -> Unit)?) {
    action?.invoke()
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        invokeSafely {
            launch {
                list.add("item")
            }
        }
    }
}
