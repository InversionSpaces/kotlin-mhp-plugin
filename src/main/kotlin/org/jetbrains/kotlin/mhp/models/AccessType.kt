package org.jetbrains.kotlin.mhp.models

enum class AccessType {
    READ,
    WRITE,
    THREAD_SAFE,
    UNKNOWN,
    ;

    fun canRaceWith(other: AccessType): Boolean =
        this == WRITE ||
            other == WRITE ||
            this == UNKNOWN ||
            other == UNKNOWN
}
