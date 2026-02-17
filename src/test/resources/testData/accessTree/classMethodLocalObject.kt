import kotlinx.coroutines.*

class MyClass {
    val data = mutableListOf<String>()

    fun doWork() {
        data.add("item")
    }
}

fun test(obj: MyClass) {
    obj.doWork()
    val local = MyClass()
    local.doWork()
}
