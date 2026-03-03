import kotlinx.coroutines.*

abstract class Runner {
    abstract suspend fun <T> run(block: suspend () -> T): T
}

suspend fun test(runner: Runner, list: MutableList<String>) {
    runner.run {
        coroutineScope {
            launch {
                <!POSSIBLE_DATA_RACE!>list<!>.add("a")
            }
            launch {
                <!POSSIBLE_DATA_RACE!>list<!>.add("b")
            }
        }
    }
}
