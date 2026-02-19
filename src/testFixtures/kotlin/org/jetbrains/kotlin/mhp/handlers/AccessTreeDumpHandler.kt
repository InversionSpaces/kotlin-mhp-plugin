package org.jetbrains.kotlin.mhp.handlers

import org.jetbrains.kotlin.mhp.services.MhpAccessTreeStorage.AccessTreeResult
import org.jetbrains.kotlin.mhp.services.mhpAccessTreeStorage
import org.jetbrains.kotlin.mhp.handlers.toSExpr
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.test.frontend.fir.FirOutputArtifact
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirAnalysisHandler
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import java.io.File

@OptIn(DirectDeclarationsAccess::class)
class AccessTreeDumpHandler(testServices: TestServices) : FirAnalysisHandler(testServices) {

    override fun processModule(module: TestModule, info: FirOutputArtifact) {
        val part = info.partsForDependsOnModules.first()
        val session = part.session
        val storage = session.mhpAccessTreeStorage

        val testFunction = part.firFiles.values
            .flatMap { it.declarations }
            .filterIsInstance<FirSimpleFunction>()
            .find { it.name == Name.identifier("test") }
            ?: error("No function named 'test' found in test file")

        val result = storage.get(testFunction.symbol)
        val tree = when (result) {
            is AccessTreeResult.Found -> result.trees.full
            is AccessTreeResult.Failed -> assertions.fail { "Access tree computation failed: ${result.exception.message}" }
            is AccessTreeResult.NotFound -> assertions.fail { "No access tree found for ${testFunction.symbol}" }
        }

        val actual = tree.toSExpr()

        val testDataFile = module.files.first().originalFile
        val expectedFile = File(testDataFile.parentFile, "${testDataFile.nameWithoutExtension}.txt")

        assertions.assertEqualsToFile(expectedFile, actual)
    }

    override fun processAfterAllModules(someAssertionWasFailed: Boolean) {}
}
