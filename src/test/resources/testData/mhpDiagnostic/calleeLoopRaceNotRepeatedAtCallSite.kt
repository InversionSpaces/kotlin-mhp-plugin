import kotlinx.coroutines.*
import kotlin.coroutines.CoroutineContext

suspend fun run(output: MutableList<String>, context: CoroutineContext) {
    while (true) {
        val scope = CoroutineScope(context)
        scope.launch {
            <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>output<!>.add("test")
        }
        <!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>output<!>.clear()
    }
}

suspend fun test() {
    val networkOutput = mutableListOf<String>()
    run(networkOutput, Dispatchers.Default)
}
