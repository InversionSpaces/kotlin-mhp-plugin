class MyClass {
    val data = mutableListOf<String>()

    fun c() {
        data.add("item")
    }

    fun b() {
        c()
    }

    fun a() {
        b()
    }
}

fun test(obj: MyClass) {
    obj.a()
}
