import kotlinx.coroutines.*

suspend fun test(
    first: suspend CoroutineScope.() -> Unit,
    second: suspend CoroutineScope.() -> Unit,
) {
    coroutineScope {
        launch(block = first)
        launch(block = second)
    }
}
