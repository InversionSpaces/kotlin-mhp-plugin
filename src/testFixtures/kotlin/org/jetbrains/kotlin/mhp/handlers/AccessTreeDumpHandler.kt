package org.jetbrains.kotlin.mhp.handlers

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.symbols.impl.FirAnonymousFunctionSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor
import org.jetbrains.kotlin.mhp.services.MhpFunctionInfoStorage.FunctionInfoResult
import org.jetbrains.kotlin.mhp.services.mhpFunctionInfoStorage
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.test.frontend.fir.FirOutputArtifact
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirAnalysisHandler
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import java.io.File

@OptIn(DirectDeclarationsAccess::class)
class AccessTreeDumpHandler(
    testServices: TestServices,
) : FirAnalysisHandler(testServices) {
    override fun processModule(
        module: TestModule,
        info: FirOutputArtifact,
    ) {
        val part = info.partsForDependsOnModules.first()
        val session = part.session
        val storage = session.mhpFunctionInfoStorage

        val testFunction =
            part.firFiles.values
                .flatMap { it.declarations }
                .filterIsInstance<FirSimpleFunction>()
                .find { it.name == Name.identifier("test") }
                ?: return

        val tree =
            when (val result = storage.get(testFunction.symbol)) {
                is FunctionInfoResult.Found -> result.info.tree
                is FunctionInfoResult.Failed ->
                    assertions.fail {
                        "Access tree computation failed: ${result.exception.message}"
                    }
                is FunctionInfoResult.NotFound -> assertions.fail { "No access tree found for ${testFunction.symbol}" }
            }

        val serializer = SExprSerializer()

        val output =
            buildString {
                append(serializer.serialize(tree))

                val body = testFunction.body ?: return@buildString
                val lambdaSymbols = LambdaCollector.collect(body)

                lambdaSymbols.forEachIndexed { index, symbol ->
                    val lambdaTree =
                        when (val result = storage.get(symbol)) {
                            is FunctionInfoResult.Found -> result.info.tree
                            is FunctionInfoResult.Failed,
                            is FunctionInfoResult.NotFound,
                            -> return@forEachIndexed
                        }

                    append("\n\n-- lambda#$index --\n")
                    append(serializer.serialize(lambdaTree))
                }
            }

        val testDataFile = module.files.first().originalFile
        val expectedFile = File(testDataFile.parentFile, "${testDataFile.nameWithoutExtension}.txt")

        assertions.assertEqualsToFile(expectedFile, output)
    }

    override fun processAfterAllModules(someAssertionWasFailed: Boolean) {}

    private class LambdaCollector private constructor() : FirVisitor<Unit, Unit>() {
        private val symbols = mutableListOf<FirAnonymousFunctionSymbol>()

        override fun visitElement(
            element: FirElement,
            data: Unit,
        ) {
            element.acceptChildren(this, data)
        }

        override fun visitAnonymousFunctionExpression(
            anonymousFunctionExpression: FirAnonymousFunctionExpression,
            data: Unit,
        ) {
            symbols.add(anonymousFunctionExpression.anonymousFunction.symbol)
            anonymousFunctionExpression.anonymousFunction.body?.acceptChildren(this, data)
        }

        companion object {
            fun collect(element: FirElement): List<FirAnonymousFunctionSymbol> {
                val collector = LambdaCollector()
                element.acceptChildren(collector, Unit)
                return collector.symbols
            }
        }
    }
}
