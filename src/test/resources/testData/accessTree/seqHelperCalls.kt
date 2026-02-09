fun readList(x: MutableList<String>) {
    x.add("read")
}

fun writeList(x: MutableList<String>) {
    x.add("write")
}

fun test(a: MutableList<String>, b: MutableList<String>) {
    readList(a)
    writeList(b)
}
