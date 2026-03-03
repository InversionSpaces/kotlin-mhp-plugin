abstract class Runner {
    abstract fun run(block: () -> Unit)
}

fun test(runner: Runner, list: MutableList<String>) {
    runner.run {
        list.add("a")
    }
}
