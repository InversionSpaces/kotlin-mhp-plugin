class MyClass {
    val data = mutableListOf<String>()

    fun addItem(item: String) {
        data.add(item)
    }
}

fun invoker(action: MyClass.(String) -> Unit, obj: MyClass) {
    obj.action("a")
}

fun test(obj: MyClass) {
    invoker(MyClass::addItem, obj)
}
