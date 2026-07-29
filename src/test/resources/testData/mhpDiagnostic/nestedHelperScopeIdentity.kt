import kotlinx.coroutines.*

fun CoroutineScope.launchAccess(list: MutableList<String>) {
    launch {
        list.add("launched")
    }
}

suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launchAccess(<!POSSIBLE_DATA_RACE, POSSIBLE_DATA_RACE!>list<!>)
        coroutineScope {
            launchAccess(<!POSSIBLE_DATA_RACE!>list<!>)
        }
        <!POSSIBLE_DATA_RACE!>list<!>.add("after")
    }
}
