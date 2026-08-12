import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

suspend fun CoroutineScope.reenter(
    action: (suspend () -> Unit)?,
    traversal: () -> Unit,
) {
    if (false) {
        reenter(null, traversal)
    }
    action?.invoke()
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        reenter(
            action = {
                launch {
                    list.add("item")
                }
            },
            traversal = {},
        )
    }
}
