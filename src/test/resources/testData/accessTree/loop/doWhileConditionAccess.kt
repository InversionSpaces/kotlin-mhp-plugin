fun test(condition: MutableList<String>, body: MutableList<String>) {
    do {
        body.add("body")
    } while (condition.isEmpty())
}
