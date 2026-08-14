package org.jetbrains.kotlin.mhp.benchmarks

import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.BenchmarkMode
import org.openjdk.jmh.annotations.Measurement
import org.openjdk.jmh.annotations.Mode
import org.openjdk.jmh.annotations.OutputTimeUnit
import org.openjdk.jmh.annotations.Param
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.annotations.Warmup
import org.openjdk.jmh.infra.Blackhole
import java.util.concurrent.TimeUnit

@BenchmarkMode(Mode.AverageTime)
@Measurement(iterations = 5, time = 3, timeUnit = TimeUnit.SECONDS)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Benchmark)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
open class MhpDeepChainBenchmark : MhpAbstractBenchmark() {

    @Param("10", "100", "1000")
    private var chainDepth: Int = 0

    @Benchmark
    fun compileAndAnalyze(blackhole: Blackhole) {
        runCompilation()
    }

    override fun getTempDirectoryPrefix(): String = "mhp-deep-chain-benchmark"

    override fun getFileName(): String = "DeepChainForwarding.kt"

    override fun buildText(): String =
        buildString {
            appendLine("import kotlinx.coroutines.*")
            appendLine()
            appendLine("fun applyAction(action: () -> Unit) = action()")
            appendLine()
            appendForwardingChain("forward", "action", "applyAction")
            appendForwardingChain("pipe", "block", "applyAction")
            appendLine("suspend fun test(list: MutableList<String>) {")
            appendLine("    coroutineScope {")
            appendLine("        launch { forward$chainDepth { list.add(\"chain-a\") } }")
            appendLine("        launch { pipe$chainDepth { list.add(\"chain-b\") } }")
            appendLine("    }")
            appendLine("}")
        }

    private fun StringBuilder.appendForwardingChain(
        name: String,
        parameterName: String,
        firstCallee: String,
    ) {
        for (index in 1..chainDepth) {
            val callee = if (index == 1) firstCallee else "$name${index - 1}"
            appendLine("fun $name$index($parameterName: () -> Unit) = $callee($parameterName)")
        }
        appendLine()
    }
}
