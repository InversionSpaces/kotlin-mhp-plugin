class MyClass {
    val data = mutableListOf<String>()

    fun addItem(item: String) {
        data.add(item)
    }
}

fun invoker(action: (String) -> Unit) {
    action("a")
}

fun test(obj: MyClass) {
    invoker(obj::addItem)
}
