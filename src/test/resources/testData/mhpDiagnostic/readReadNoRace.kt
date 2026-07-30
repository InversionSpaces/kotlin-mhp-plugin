import kotlinx.coroutines.*

class Box(var value: Int)

suspend fun test(box: Box) {
    coroutineScope {
        launch {
            val first = box.value
        }
        launch {
            val second = box.value
        }
    }
}
