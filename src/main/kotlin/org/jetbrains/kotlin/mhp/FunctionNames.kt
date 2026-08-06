package org.jetbrains.kotlin.mhp

import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

object FunctionNames {
    val limitedParallelism = CallableId(
        FqName("kotlinx.coroutines"),
        FqName("CoroutineDispatcher"),
        Name.identifier("limitedParallelism"),
    )

    val coroutineScope = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("coroutineScope"),
    )

    val launch = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("launch"),
    )

    val async = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("async"),
    )

    val withContext = CallableId(
        FqName("kotlinx.coroutines"),
        Name.identifier("withContext"),
    )

    // kotlin scope functions
    val let = CallableId(FqName("kotlin"), Name.identifier("let"))
    val run = CallableId(FqName("kotlin"), Name.identifier("run"))
    val also = CallableId(FqName("kotlin"), Name.identifier("also"))
    val apply = CallableId(FqName("kotlin"), Name.identifier("apply"))
    val with = CallableId(FqName("kotlin"), Name.identifier("with"))
    val synchronized = CallableId(FqName("kotlin"), Name.identifier("synchronized"))
    val repeat = CallableId(FqName("kotlin"), Name.identifier("repeat"))

    // kotlin.collections functions
    val forEach = CallableId(FqName("kotlin.collections"), Name.identifier("forEach"))
    val map = CallableId(FqName("kotlin.collections"), Name.identifier("map"))
    val filter = CallableId(FqName("kotlin.collections"), Name.identifier("filter"))
    val flatMap = CallableId(FqName("kotlin.collections"), Name.identifier("flatMap"))
    val buildList = CallableId(FqName("kotlin.collections"), Name.identifier("buildList"))
    val buildSet = CallableId(FqName("kotlin.collections"), Name.identifier("buildSet"))
    val buildMap = CallableId(FqName("kotlin.collections"), Name.identifier("buildMap"))

    // kotlin.text functions
    val buildString = CallableId(FqName("kotlin.text"), Name.identifier("buildString"))
}
