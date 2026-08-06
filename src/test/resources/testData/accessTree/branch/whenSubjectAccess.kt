fun test(source: MutableList<String>, body: MutableList<String>) {
    when (val subject = source.firstOrNull()) {
        null -> body.add("empty")
        else -> body.add(subject)
    }
}
