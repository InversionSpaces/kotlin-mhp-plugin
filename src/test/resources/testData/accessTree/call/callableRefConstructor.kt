class Container(val items: MutableList<String>)

fun invoker(factory: (MutableList<String>) -> Container) {
    factory(mutableListOf())
}

fun test(list: MutableList<String>) {
    list.add("before")
    invoker(::Container)
}
