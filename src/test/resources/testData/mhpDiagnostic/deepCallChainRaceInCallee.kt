// FILE: setupTimeout.kt
import kotlinx.coroutines.*
import kotlin.coroutines.CoroutineContext

suspend fun setupTimeout(callContext: CoroutineContext) {
    @OptIn(DelicateCoroutinesApi::class)
    GlobalScope.launch {
        <!POSSIBLE_DATA_RACE!>callContext<!>.job.cancel()
    }

    <!POSSIBLE_DATA_RACE!>callContext<!>.job.invokeOnCompletion {
    }
}

// FILE: main.kt
import kotlinx.coroutines.*
import kotlin.coroutines.CoroutineContext

suspend fun test(callContext: CoroutineContext) {
    setupTimeout(callContext)
}
