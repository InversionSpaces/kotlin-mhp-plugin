import kotlinx.coroutines.*

class Container {
    val items = mutableListOf<String>()

    fun addItem() {
        items.add("item")
    }
}

class Processor {
    fun run(container: Container) {
        container.addItem()
    }
}

suspend fun test(container: Container, processor: Processor) {
    coroutineScope {
        launch {
            processor.run(<!POSSIBLE_DATA_RACE!>container<!>)
        }
        launch {
            <!POSSIBLE_DATA_RACE!>container<!>.addItem()
        }
    }
}
