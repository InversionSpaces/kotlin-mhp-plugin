class MyClass {
    val data = mutableListOf<String>()

    fun addItem(item: String) {
        data.add(item)
    }

    fun process(action: (String) -> Unit) {
        action("a")
    }

    fun doWork() {
        process(::addItem)
    }
}

fun test(obj: MyClass) {
    obj.doWork()
}
