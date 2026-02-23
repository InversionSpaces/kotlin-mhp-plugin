class MyClass {
    val data = mutableListOf<String>()

    fun addItem(item: String) {
        data.add(item)
    }
}

fun test(obj: MyClass) {
    listOf("a").forEach(obj::addItem)
}
