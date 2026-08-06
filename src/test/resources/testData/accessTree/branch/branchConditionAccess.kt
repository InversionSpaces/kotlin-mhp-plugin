fun test(
    condition: MutableList<String>,
    first: MutableList<String>,
    second: MutableList<String>,
) {
    if (condition.isEmpty()) {
        first.add("first")
    } else {
        second.add("second")
    }
}
