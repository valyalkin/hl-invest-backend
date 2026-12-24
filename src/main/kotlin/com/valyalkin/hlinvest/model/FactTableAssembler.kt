package com.valyalkin.hlinvest.model

import java.time.LocalDate
import java.util.UUID

/**
 * Builds the facts table from the rows filed on or before `asOf` (002 research R-116). Pure: the
 * repository has already dropped every row filed after `asOf`.
 *
 * - A column is one (period kind, fiscal year); its dates come from the year's duration facts,
 *   else its balance-sheet date. Columns are newest first.
 * - A cell's current value is the latest-filed row; earlier rows are its history, oldest first.
 *   Where a per-class value exists (Visa, Berkshire), the estimates it replaces are left out.
 * - Gaps are shown only in the current view. In an as-of view a fact without a value in a shown
 *   column is `UNKNOWN_AS_OF`: the past view cannot know what was missing then.
 */
object FactTableAssembler {
    @Suppress("LongParameterList")
    fun assemble(
        companyId: UUID,
        asOf: LocalDate,
        currentView: Boolean,
        factRulesVersion: String?,
        values: List<FactValue>,
        gaps: List<FactGap>,
    ): FactTable {
        val shownGaps = if (currentView) gaps else emptyList()
        val periods = periodsOf(values)
        val index = periods.withIndex().associate { (i, p) -> ColumnKey(p.kind, p.fiscalYear) to i }
        val byCell = values.groupBy { CellKey(it.factKey, ColumnKey(it.periodKind, it.fiscalYear)) }
        val gapsByCell = shownGaps.associateBy { CellKey(it.factKey, ColumnKey(PeriodKind.ANNUAL, it.fiscalYear)) }
        val keys = (values.map { it.factKey } + shownGaps.map { it.factKey }).toSortedSet()
        val rows =
            keys.map { key ->
                val cells =
                    periods.indices.mapNotNull { i ->
                        val column = ColumnKey(periods[i].kind, periods[i].fiscalYear)
                        cellOf(i, byCell[CellKey(key, column)], gapsByCell[CellKey(key, column)], currentView)
                    }
                FactRow(key, primaryConcept(cells), cells)
            }
        return FactTable(companyId, asOf, currentView, factRulesVersion, periods, rows)
    }

    private fun cellOf(
        index: Int,
        values: List<FactValue>?,
        gap: FactGap?,
        currentView: Boolean,
    ): FactCell? {
        if (!values.isNullOrEmpty()) {
            // 003 R-211: per-class values replace the estimate (marked F) made from the same filings.
            val perClass = values.any { it.shareClassBasis != null }
            val shown = if (perClass) values.filterNot { it.fallback && it.shareClassBasis == null } else values
            val ordered = shown.sortedWith(compareBy({ it.filing.filedOn }, { it.filing.accessionNumber }))
            return FactCell(index, CellStatus.VALUE, ordered.last(), ordered.dropLast(1), null)
        }
        return when {
            gap != null -> FactCell(index, CellStatus.GAP, null, emptyList(), gap)
            !currentView -> FactCell(index, CellStatus.UNKNOWN_AS_OF, null, emptyList(), null)
            else -> null
        }
    }

    private fun periodsOf(values: List<FactValue>): List<FactPeriod> =
        values
            .groupBy { ColumnKey(it.periodKind, it.fiscalYear) }
            .map { (column, rows) ->
                val durations = rows.filter { it.periodStart != null }
                val dated = durations.ifEmpty { rows }
                val (start, end) =
                    dated
                        .groupingBy { it.periodStart to it.periodEnd }
                        .eachCount()
                        .entries
                        .sortedWith(
                            compareByDescending<Map.Entry<Pair<LocalDate?, LocalDate>, Int>> { it.value }
                                .thenByDescending { it.key.second },
                        ).first()
                        .key
                FactPeriod(column.fiscalYear, column.kind, start, end)
            }.sortedWith(compareByDescending<FactPeriod> { it.periodEnd }.thenBy { it.kind })

    private fun primaryConcept(cells: List<FactCell>): String? =
        cells
            .mapNotNull { it.current?.concept }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()
            ?.key

    private data class ColumnKey(
        val kind: PeriodKind,
        val fiscalYear: Int,
    )

    private data class CellKey(
        val factKey: String,
        val column: ColumnKey,
    )
}
