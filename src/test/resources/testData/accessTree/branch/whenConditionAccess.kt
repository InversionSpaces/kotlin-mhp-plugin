fun test(
    firstCondition: MutableList<String>,
    secondCondition: MutableList<String>,
    body: MutableList<String>,
) {
    when {
        firstCondition.isEmpty() -> body.add("first")
        secondCondition.isEmpty() -> body.add("second")
        else -> body.add("else")
    }
}
