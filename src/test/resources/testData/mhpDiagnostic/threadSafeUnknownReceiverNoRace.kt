import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*

suspend fun test(value: AtomicInteger) {
    coroutineScope {
        launch {
            value.incrementAndGet()
        }
        launch {
            value.incrementAndGet()
        }
    }
}
