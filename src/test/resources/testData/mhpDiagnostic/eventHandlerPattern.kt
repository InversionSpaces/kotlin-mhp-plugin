import kotlinx.coroutines.*

abstract class EventHandlerFactory {
    abstract fun create(block: () -> Unit): Any
}

fun createHandler(factory: EventHandlerFactory, scope: CoroutineScope, handler: () -> Unit): Any {
    return factory.create {
        scope.launch { handler() }
    }
}

suspend fun test(factory: EventHandlerFactory, list: MutableList<String>) {
    coroutineScope {
        createHandler(factory, this) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("open")
        }
        createHandler(factory, this) {
            <!POSSIBLE_DATA_RACE!>list<!>.add("bufferedAmountLow")
        }
    }
}
