class MyClass {
    val own = mutableListOf<String>()

    fun process(other: MutableList<String>) {
        own.add("a")
        other.add("b")
    }
}

fun test(obj: MyClass, list: MutableList<String>) {
    obj.process(list)
}
