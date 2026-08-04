import java.util.Objects
import kotlinx.coroutines.*

typealias SafeText = String

abstract class UnknownCode {
    abstract fun consume(arg: Any?)
}

suspend fun test(first: UnknownCode, second: UnknownCode, value: SafeText?) {
    coroutineScope {
        launch {
            first.consume(value)
        }
        launch {
            second.consume(value)
        }
    }
}
