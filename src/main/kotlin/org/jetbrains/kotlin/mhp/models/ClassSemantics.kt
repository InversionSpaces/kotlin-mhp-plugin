package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.mhp.mapToSet
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName

enum class ClassSemantics {
    IMMUTABLE,
    THREAD_SAFE,
}

// TODO: Make configurable
object HardcodedClassSemantics {
    private val immutableClasses = classIds(
        "kotlin.Boolean",
        "kotlin.Byte",
        "kotlin.Char",
        "kotlin.Double",
        "kotlin.Float",
        "kotlin.Int",
        "kotlin.Long",
        "kotlin.Short",
        "kotlin.String",
        "kotlin.UByte",
        "kotlin.UInt",
        "kotlin.ULong",
        "kotlin.UShort",
        "kotlin.time.Duration",
        "java.math.BigDecimal",
        "java.math.BigInteger",
        "java.net.URI",
        "java.util.UUID",
        "java.time.DayOfWeek",
        "java.time.Duration",
        "java.time.Instant",
        "java.time.LocalDate",
        "java.time.LocalDateTime",
        "java.time.LocalTime",
        "java.time.Month",
        "java.time.MonthDay",
        "java.time.OffsetDateTime",
        "java.time.OffsetTime",
        "java.time.Period",
        "java.time.Year",
        "java.time.YearMonth",
        "java.time.ZoneId",
        "java.time.ZoneOffset",
        "java.time.ZonedDateTime",
    )

    private val threadSafeClasses = classIds(
        "java.util.concurrent.ConcurrentHashMap",
        "java.util.concurrent.ConcurrentMap",
        "java.util.concurrent.ConcurrentNavigableMap",
        "java.util.concurrent.ConcurrentLinkedDeque",
        "java.util.concurrent.ConcurrentLinkedQueue",
        "java.util.concurrent.ConcurrentSkipListMap",
        "java.util.concurrent.ConcurrentSkipListSet",
        "java.util.concurrent.CopyOnWriteArrayList",
        "java.util.concurrent.CopyOnWriteArraySet",
        "java.util.concurrent.ArrayBlockingQueue",
        "java.util.concurrent.BlockingDeque",
        "java.util.concurrent.BlockingQueue",
        "java.util.concurrent.DelayQueue",
        "java.util.concurrent.LinkedBlockingDeque",
        "java.util.concurrent.LinkedBlockingQueue",
        "java.util.concurrent.LinkedTransferQueue",
        "java.util.concurrent.PriorityBlockingQueue",
        "java.util.concurrent.SynchronousQueue",
        "java.util.concurrent.TransferQueue",
        "java.util.concurrent.atomic.AtomicBoolean",
        "java.util.concurrent.atomic.AtomicInteger",
        "java.util.concurrent.atomic.AtomicIntegerArray",
        "java.util.concurrent.atomic.AtomicLong",
        "java.util.concurrent.atomic.AtomicLongArray",
        "java.util.concurrent.atomic.AtomicMarkableReference",
        "java.util.concurrent.atomic.AtomicReference",
        "java.util.concurrent.atomic.AtomicReferenceArray",
        "java.util.concurrent.atomic.AtomicStampedReference",
        "java.util.concurrent.atomic.DoubleAccumulator",
        "java.util.concurrent.atomic.DoubleAdder",
        "java.util.concurrent.atomic.LongAccumulator",
        "java.util.concurrent.atomic.LongAdder",
        "kotlinx.atomicfu.AtomicBoolean",
        "kotlinx.atomicfu.AtomicInt",
        "kotlinx.atomicfu.AtomicLong",
        "kotlinx.atomicfu.AtomicRef",
        "kotlinx.coroutines.channels.Channel",
        "kotlinx.coroutines.channels.ReceiveChannel",
        "kotlinx.coroutines.channels.SendChannel",
        "kotlinx.coroutines.flow.MutableSharedFlow",
        "kotlinx.coroutines.flow.MutableStateFlow",
        "kotlinx.coroutines.flow.SharedFlow",
        "kotlinx.coroutines.flow.StateFlow",
    )

    fun classify(classId: ClassId): ClassSemantics? =
        when (classId) {
            in immutableClasses -> ClassSemantics.IMMUTABLE
            in threadSafeClasses -> ClassSemantics.THREAD_SAFE
            else -> null
        }

    private fun classIds(vararg fqNames: String): Set<ClassId> =
        fqNames.mapToSet { ClassId.topLevel(FqName(it)) }
}

fun ValueSymbol.classSemantics(session: FirSession): ClassSemantics? =
    classId(session)?.let(HardcodedClassSemantics::classify)
