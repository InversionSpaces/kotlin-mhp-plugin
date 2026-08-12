import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

fun launchWith(
    launcher: (
        CoroutineContext,
        CoroutineStart,
        suspend CoroutineScope.() -> Unit,
    ) -> Job,
    block: suspend CoroutineScope.() -> Unit,
) {
    launcher(EmptyCoroutineContext, CoroutineStart.DEFAULT, block)
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            launchWith(this::launch) {
                list.add("first")
            }
            launchWith(this::launch) {
                list.add("second")
            }
        }
    }
}
