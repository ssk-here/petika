package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: the display-currency catalog (B-7c). Display-only — expense JSON always
 * stores raw numbers; this just picks the symbol shown on the Expenses/Home screens.
 */
class CurrenciesTest {

    @Test
    fun rupeeIsFirstAndDefault() {
        assertEquals("INR", Currencies.TOP.first().code)
        assertEquals("INR", Currencies.DEFAULT_CODE)
        assertEquals("₹", Currencies.symbolFor("INR"))
    }

    @Test
    fun hasTwentyCurrencies() {
        assertEquals(20, Currencies.TOP.size)
    }

    @Test
    fun allEntriesHaveCodeSymbolAndName() {
        Currencies.TOP.forEach {
            assertTrue(it.code.isNotBlank())
            assertTrue(it.symbol.isNotBlank())
            assertTrue(it.name.isNotBlank())
        }
    }

    @Test
    fun codesAreUniqueAndThreeLetters() {
        assertEquals(Currencies.TOP.size, Currencies.TOP.map { it.code }.toSet().size)
        assertTrue(Currencies.TOP.all { it.code.length == 3 })
    }

    @Test
    fun symbolFor_unknownCodeFallsBackToRupee() {
        assertEquals("₹", Currencies.symbolFor("XYZ"))
        assertEquals("₹", Currencies.symbolFor(""))
    }

    @Test
    fun symbolFor_knownCodesResolve() {
        assertEquals("$", Currencies.symbolFor("USD"))
        assertEquals("€", Currencies.symbolFor("EUR"))
        assertEquals("A$", Currencies.symbolFor("AUD"))
    }

    /** Dollar-sharing currencies keep distinct prefixes so the display stays unambiguous. */
    @Test
    fun dollarFamilyHasDistinctPrefixes() {
        val dollars = listOf("USD", "AUD", "CAD", "HKD", "SGD", "NZD", "MXN").map { Currencies.symbolFor(it) }
        assertEquals("no two dollar currencies share a symbol", dollars.size, dollars.toSet().size)
    }

    @Test
    fun labelFor_includesSymbolCodeAndName() {
        val label = Currencies.labelFor("INR")
        assertTrue(label.contains("₹") && label.contains("INR") && label.contains("Indian Rupee"))
    }
}
