class Container(val items: MutableList<String>)

fun test(list: MutableList<String>) {
    val c = Container(list)
    list.add("a")
}
