import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

@OptIn(DelicateCoroutinesApi::class)
val MutableList<String>.launching: Unit
    get() {
        GlobalScope.launch {
            add("getter")
        }
    }

fun consume(value: Any) = Unit

fun test(list: MutableList<String>) {
    consume(<!POSSIBLE_DATA_RACE!>list<!>.launching)
    <!POSSIBLE_DATA_RACE!>list<!>.add("caller")
}
