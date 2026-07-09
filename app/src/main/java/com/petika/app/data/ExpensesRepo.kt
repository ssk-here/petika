package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.YearMonth
import java.util.UUID

data class Expense(
    val id: String = UUID.randomUUID().toString(),
    val day: Int,
    val amount: Double,
    val note: String
)

/**
 * One JSON file per month in the vault's Expenses folder, e.g. expenses-2026-07.json,
 * so each month's spending can be analyzed by any tool independently.
 *
 * Loaded months are cached in [months] (keyed by "yyyy-MM") so the Home month-total
 * card and an open Expenses screen stay in sync after a quick-add — same
 * StateFlow pattern as the other eight repos (P1-4).
 */
object ExpensesRepo {

    private val _months = MutableStateFlow<Map<String, List<Expense>>>(emptyMap())
    val months: StateFlow<Map<String, List<Expense>>> = _months.asStateFlow()

    fun key(ym: YearMonth): String = "%04d-%02d".format(ym.year, ym.monthValue)

    fun fileFor(ym: YearMonth): String = "expenses-${key(ym)}.json"

    /** Cached list for [ym], or empty if not loaded yet. */
    fun monthOf(ym: YearMonth): List<Expense> = _months.value[key(ym)] ?: emptyList()

    suspend fun loadMonth(context: Context, ym: YearMonth): List<Expense> {
        val list = VaultJson.loadIn(
            context, VaultBootstrap.EXPENSES_FOLDER, fileFor(ym), "Expenses", emptyList()
        ) { parse(it) }
        _months.value = _months.value + (key(ym) to list)
        return list
    }

    suspend fun add(context: Context, ym: YearMonth, expense: Expense): List<Expense> =
        persist(context, ym, loadMonth(context, ym) + expense)

    suspend fun remove(context: Context, ym: YearMonth, id: String): List<Expense> =
        persist(context, ym, loadMonth(context, ym).filter { it.id != id })

    /** Update an existing expense in place, matched by id (P3-7). */
    suspend fun edit(context: Context, ym: YearMonth, expense: Expense): List<Expense> =
        persist(context, ym, loadMonth(context, ym).map { if (it.id == expense.id) expense else it })

    private suspend fun persist(context: Context, ym: YearMonth, list: List<Expense>): List<Expense> {
        _months.value = _months.value + (key(ym) to list)
        VaultJson.writeIn(context, VaultBootstrap.EXPENSES_FOLDER, fileFor(ym), serialize(ym, list))
        return list
    }

    internal fun parse(text: String): List<Expense> {
        val arr = JSONObject(text).optJSONArray("expenses") ?: JSONArray()
        val list = mutableListOf<Expense>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                Expense(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    day = o.getInt("day"),
                    amount = o.getDouble("amount"),
                    note = o.optString("note")
                )
            )
        }
        return list
    }

    internal fun serialize(ym: YearMonth, list: List<Expense>): String {
        val arr = JSONArray()
        list.sortedBy { it.day }.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("day", e.day)
                    .put("amount", e.amount)
                    .put("note", e.note)
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("month", key(ym))
            .put("expenses", arr)
            .toString(2)
    }
}
