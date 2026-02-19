class MyClass {
    val action: (MutableList<String>) -> Unit = { it.add("item") }

    fun doWork(list: MutableList<String>) {
        action(list)
    }
}

fun test(obj: MyClass, list: MutableList<String>) {
    obj.doWork(list)
}
