package org.example.mhp

import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

object FunctionNames {
    val coroutineScope = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("coroutineScope")
    )

    val launch = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("launch")
    )

    val withContext = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("withContext")
    )
}
