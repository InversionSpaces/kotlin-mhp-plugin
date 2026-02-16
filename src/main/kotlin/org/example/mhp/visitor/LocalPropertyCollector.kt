package org.example.mhp.visitor

import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitor

class LocalPropertyCollector private constructor() : FirVisitor<Unit, Unit>() {
    private val properties = mutableSetOf<FirPropertySymbol>()

    override fun visitElement(element: FirElement, data: Unit) {
        element.acceptChildren(this, data)
    }

    override fun visitProperty(property: FirProperty, data: Unit) {
        if (property.symbol.isLocal) {
            properties.add(property.symbol)
        }
        property.acceptChildren(this, data)
    }

    override fun visitAnonymousFunction(anonymousFunction: FirAnonymousFunction, data: Unit) {
        // Don't descend into lambda bodies — their properties belong to the lambda's scope
    }

    override fun visitLoop(loop: FirLoop, data: Unit) {
        // Don't descend into loop bodies — their properties belong to the loop's scope
    }

    companion object {
        fun collect(element: FirElement): Set<FirPropertySymbol> {
            val collector = LocalPropertyCollector()
            element.acceptChildren(collector, Unit)
            return collector.properties
        }
    }
}
