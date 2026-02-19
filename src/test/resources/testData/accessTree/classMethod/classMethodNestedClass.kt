class Container {
    val items = mutableListOf<String>()

    fun addItem() {
        items.add("item")
    }
}

class Wrapper {
    val container = Container()

    fun process() {
        container.addItem()
    }
}

fun test(w: Wrapper) {
    w.process()
}
