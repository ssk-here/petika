package com.petika.app.data

/** A display currency: ISO [code], the [symbol] shown on the Expenses screen, and a [name]. */
data class Currency(val code: String, val symbol: String, val name: String)

/**
 * The currency choice is DISPLAY-ONLY (B-7c): Expenses JSON always stores raw numbers,
 * never a currency. Picking a currency here only changes the symbol shown on the
 * Expenses total/history and the Home month card. Petika does not support mixing
 * currencies within a vault — every amount is shown in the one selected currency.
 *
 * The top ~20 currencies by usage; the Indian Rupee is first and the default. Currencies
 * that share the "$" glyph get a distinct prefix (A$, C$, HK$, …) so the display stays
 * unambiguous.
 */
object Currencies {

    const val DEFAULT_CODE = "INR"

    val TOP: List<Currency> = listOf(
        Currency("INR", "₹", "Indian Rupee"),
        Currency("USD", "$", "US Dollar"),
        Currency("EUR", "€", "Euro"),
        Currency("GBP", "£", "British Pound"),
        Currency("JPY", "¥", "Japanese Yen"),
        Currency("CNY", "¥", "Chinese Yuan"),
        Currency("AUD", "A$", "Australian Dollar"),
        Currency("CAD", "C$", "Canadian Dollar"),
        Currency("CHF", "CHF", "Swiss Franc"),
        Currency("HKD", "HK$", "Hong Kong Dollar"),
        Currency("SGD", "S$", "Singapore Dollar"),
        Currency("AED", "AED", "UAE Dirham"),
        Currency("SAR", "SAR", "Saudi Riyal"),
        Currency("KRW", "₩", "South Korean Won"),
        Currency("BRL", "R$", "Brazilian Real"),
        Currency("RUB", "₽", "Russian Ruble"),
        Currency("ZAR", "R", "South African Rand"),
        Currency("MXN", "Mex$", "Mexican Peso"),
        Currency("NZD", "NZ$", "New Zealand Dollar"),
        Currency("THB", "฿", "Thai Baht")
    )

    fun byCode(code: String): Currency? = TOP.firstOrNull { it.code == code }

    /** Symbol for a stored code; falls back to the default (₹) for an unknown/legacy value. */
    fun symbolFor(code: String): String = byCode(code)?.symbol ?: symbolFor(DEFAULT_CODE)

    /** Dropdown label, e.g. "₹  INR — Indian Rupee". */
    fun labelFor(code: String): String =
        byCode(code)?.let { "${it.symbol}  ${it.code} — ${it.name}" } ?: code
}
