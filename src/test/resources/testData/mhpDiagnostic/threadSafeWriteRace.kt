import java.util.Objects
import kotlinx.coroutines.*

abstract class UnknownCode {
    abstract fun consume(arg: Any?)
}

suspend fun test(u: UnknownCode) {
    var value = "initial"
    coroutineScope {
        launch {
            u.consume(<!POSSIBLE_DATA_RACE!>value<!>)
        }
        launch {
            <!POSSIBLE_DATA_RACE!>value = "updated"<!>
        }
    }
}
