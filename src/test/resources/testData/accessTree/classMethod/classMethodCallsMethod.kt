import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    fun CoroutineScope.inner() {
        launch {
            data.add("item")
        }
    }

    fun CoroutineScope.outer() {
        inner()
    }
}

suspend fun test(obj: MyClass) {
    with(obj) {
        coroutineScope {
            outer()
        }
    }
}
