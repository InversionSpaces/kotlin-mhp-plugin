fun test(x: MutableList<String>, y: MutableList<String>, z: MutableList<String>) {
    when (1) {
        1 -> x.add("a")
        2 -> y.add("b")
        else -> z.add("c")
    }
}
