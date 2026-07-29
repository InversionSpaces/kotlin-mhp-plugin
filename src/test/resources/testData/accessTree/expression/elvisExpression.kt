fun left(list: MutableList<String>): String? = null

fun right(list: MutableList<String>): String = ""

fun test(list: MutableList<String>) {
    left(list) ?: right(list)
}
