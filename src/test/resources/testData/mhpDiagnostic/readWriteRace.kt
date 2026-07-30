import kotlinx.coroutines.*

class Box(var value: Int)

suspend fun test(box: Box) {
    coroutineScope {
        launch {
            val observed = <!POSSIBLE_DATA_RACE!>box.value<!>
        }
        launch {
            <!POSSIBLE_DATA_RACE!>box.value = 1<!>
        }
    }
}
