package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

object PropertyNames {
    val mainDispatcher = CallableId(
        FqName("kotlinx.coroutines"),
        FqName("Dispatchers"),
        Name.identifier("Main"),
    )

    val immediateDispatcher = CallableId(
        FqName("kotlinx.coroutines"),
        FqName("MainCoroutineDispatcher"),
        Name.identifier("immediate"),
    )
}
