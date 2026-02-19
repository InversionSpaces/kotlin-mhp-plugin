import kotlinx.coroutines.*

class MyClass {
    val x = mutableListOf<String>()
    val y = mutableListOf<String>()

    fun workX() {
        x.add("a")
    }

    fun workY() {
        y.add("b")
    }
}

suspend fun test(obj: MyClass) {
    coroutineScope {
        launch {
            obj.workX()
        }
        launch {
            obj.workY()
        }
    }
}
