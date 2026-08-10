package org.jetbrains.kotlin.mhp.handlers

import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction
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

        val testFunction = part.firFiles.values
            .flatMap { it.declarations }
            .filterIsInstance<FirSimpleFunction>()
            .find { it.name == Name.identifier("test") }
            ?: return

        val tree = when (val result = storage.get(testFunction.symbol)) {
            is FunctionInfoResult.Found -> result.info
            is FunctionInfoResult.Failed ->
                assertions.fail {
                    "Access tree computation failed: ${result.exception.message}"
                }
            is FunctionInfoResult.NotFound -> assertions.fail { "No access tree found for ${testFunction.symbol}" }
        }

        val treeArguments = TreeArgumentCollector.collect(listOf(tree))
        val serializer = SExprSerializer(treeArguments::numberOf)
        val serializedTree = serializer.serialize(tree)
        val serializedTreeArguments = treeArguments.treeArguments.map { serializer.serialize(it.tree) }

        val output = buildString {
            append(serializedTree)
            serializedTreeArguments.forEachIndexed { index, treeArgument ->
                append("\n\n-- tree argument#$index --\n")
                append(treeArgument)
            }
        }

        val testDataFile = module.files.first().originalFile
        val expectedFile = File(testDataFile.parentFile, "${testDataFile.nameWithoutExtension}.txt")

        assertions.assertEqualsToFile(expectedFile, output)
    }

    override fun processAfterAllModules(someAssertionWasFailed: Boolean) {}
}
