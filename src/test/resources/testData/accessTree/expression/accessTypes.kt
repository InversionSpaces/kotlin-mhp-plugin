class Box(var value: Int)

fun test(read: Box, write: Box, unknown: MutableList<String>) {
    val copy = read.value
    write.value = copy
    unknown.add("item")
}
