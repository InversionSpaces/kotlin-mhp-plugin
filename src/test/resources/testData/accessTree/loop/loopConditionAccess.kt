fun test(condition: MutableList<String>, body: MutableList<String>) {
    while (condition.isEmpty()) {
        body.add("body")
    }
}
