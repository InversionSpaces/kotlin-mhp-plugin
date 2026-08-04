import kotlinx.coroutines.*

class Box

abstract class UnknownCode {
    abstract fun consume(first: Any?, second: Any?)
}

suspend fun test(first: UnknownCode, second: UnknownCode, value: String, box: Box) {
    coroutineScope {
        launch {
            first.consume(value, <!POSSIBLE_DATA_RACE!>box<!>)
        }
        launch {
            second.consume(value, <!POSSIBLE_DATA_RACE!>box<!>)
        }
    }
}
