abstract class Base {
    abstract fun doSomething(x: MutableList<String>)
}

fun invoker(action: (MutableList<String>) -> Unit, list: MutableList<String>) {
    action(list)
}

fun test(base: Base, list: MutableList<String>) {
    invoker(base::doSomething, list)
}
