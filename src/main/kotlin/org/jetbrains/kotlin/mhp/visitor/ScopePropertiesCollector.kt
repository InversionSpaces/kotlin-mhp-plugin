package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirDoWhileLoop
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.FirWhileLoop
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor

internal val FirProperty.isTrackableLocal: Boolean
    get() = symbol.isLocal && !name.isSpecial

class ScopePropertiesCollector private constructor() : FirVisitor<Unit, Unit>() {
    private val properties = mutableSetOf<FirPropertySymbol>()

    override fun visitElement(
        element: FirElement,
        data: Unit,
    ) {
        element.acceptChildren(this, data)
    }

    override fun visitProperty(
        property: FirProperty,
        data: Unit,
    ) {
        if (property.isTrackableLocal) {
            properties.add(property.symbol)
        }
        property.acceptChildren(this, data)
    }

    override fun visitAnonymousFunction(
        anonymousFunction: FirAnonymousFunction,
        data: Unit,
    ) {
        // Don't descend into lambda bodies - their properties belong to the lambda's scope
    }

    override fun visitBlock(
        block: FirBlock,
        data: Unit,
    ) {
        // Don't descend into nested blocks - their properties belong to the nested block's scope
    }

    override fun visitWhileLoop(
        whileLoop: FirWhileLoop,
        data: Unit,
    ) {
        // Don't descend into loop bodies - their properties belong to the loop's scope
    }

    override fun visitDoWhileLoop(
        doWhileLoop: FirDoWhileLoop,
        data: Unit,
    ) {
        // Don't descend into loop bodies - their properties belong to the loop's scope
    }

    override fun visitWhenExpression(
        whenExpression: FirWhenExpression,
        data: Unit,
    ) {
        // Don't descend into when/if branches - their properties belong to the branch's scope
    }

    companion object {
        fun collect(element: FirElement): Set<FirPropertySymbol> {
            val collector = ScopePropertiesCollector()
            element.acceptChildren(collector, Unit)
            return collector.properties
        }
    }
}
