import kotlinx.coroutines.*

class MyClass {
    var value = 0
}

suspend fun test(obj: MyClass) {
    coroutineScope {
        launch {
            obj.value = 1
        }
    }
}
