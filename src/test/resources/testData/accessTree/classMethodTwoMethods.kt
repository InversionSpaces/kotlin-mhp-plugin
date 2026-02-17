import kotlinx.coroutines.*

class MyClass {
    val x = mutableListOf<String>()
    val y = mutableListOf<String>()

    fun CoroutineScope.workX() {
        launch {
            x.add("a")
        }
    }

    fun CoroutineScope.workY() {
        launch {
            y.add("b")
        }
    }
}

suspend fun test(obj: MyClass) {
    with(obj) {
        coroutineScope {
            workX()
            workY()
        }
    }
}
