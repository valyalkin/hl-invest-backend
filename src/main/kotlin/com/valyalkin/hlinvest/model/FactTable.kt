package com.valyalkin.hlinvest.model

import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/** `financial_facts.period_kind` (002 research R-110). */
enum class PeriodKind { ANNUAL, TRANSITION }

/** How a stored row differs from the one before it for the same period (research R-110). */
enum class ChangeKind { ORIGINAL, RESTATEMENT, SPLIT }

enum class GapReason { NOT_REPORTED, NO_MAPPED_LINE, FAILED_CHECK }

/** A 10-K the value comes from, with its page on the SEC site. */
data class FilingRef(
    val accessionNumber: String,
    val form: String,
    val filedOn: LocalDate,
    val cik: Int,
) {
    /** `https://www.sec.gov/Archives/edgar/data/{cik}/{accession without dashes}/`. */
    val url: String get() = "https://www.sec.gov/Archives/edgar/data/$cik/${accessionNumber.replace("-", "")}/"
}

/** One stored `financial_facts` row, as filed (append-only, never converted). */
data class FactValue(
    val factKey: String,
    val periodKind: PeriodKind,
    val fiscalYear: Int,
    val periodStart: LocalDate?,
    val periodEnd: LocalDate,
    val value: BigDecimal,
    val unit: String,
    val currency: String?,
    val concept: String,
    val fallback: Boolean,
    val derivedFrom: List<String>?,
    val source: DataSource,
    val changeKind: ChangeKind,
    val filing: FilingRef,
    /** Set on values expressed in equivalents of one class (Visa, Berkshire; 003 R-211). */
    val shareClassBasis: String? = null,
    /** Share facts only: the value on the basis of the view's date; null when no split applies (003 R-212). */
    val adjustedValue: BigDecimal? = null,
    /** The basis class's splits with `filedOn < effective <= asOf`, oldest first. */
    val splitsApplied: List<Split> = emptyList(),
)

/** A `fact_gaps` row: an applicable fact with no usable value for a fiscal year. */
data class FactGap(
    val factKey: String,
    val fiscalYear: Int,
    val reason: GapReason,
    val checkName: String?,
    val rawValue: BigDecimal?,
    val rawUnit: String?,
    val filing: FilingRef?,
)

/** A column of the facts table: one fiscal year (or transition period) of the company. */
data class FactPeriod(
    val fiscalYear: Int,
    val kind: PeriodKind,
    val periodStart: LocalDate?,
    val periodEnd: LocalDate,
)

enum class CellStatus { VALUE, GAP, UNKNOWN_AS_OF }

data class FactCell(
    val periodIndex: Int,
    val status: CellStatus,
    val current: FactValue?,
    /** Earlier values for the same period, oldest first. */
    val history: List<FactValue>,
    val gap: FactGap?,
) {
    val restated: Boolean get() = (history + listOfNotNull(current)).any { it.changeKind == ChangeKind.RESTATEMENT }
    val splitAdjusted: Boolean get() = (history + listOfNotNull(current)).any { it.changeKind == ChangeKind.SPLIT }
}

data class FactRow(
    val factKey: String,
    /** The most common concept among the row's current values (002 research R-109). */
    val primaryConcept: String?,
    val cells: List<FactCell>,
)

data class FactTable(
    val companyId: UUID,
    val asOf: LocalDate,
    /** True when [asOf] is today: only then are gaps included. */
    val currentView: Boolean,
    val factRulesVersion: String?,
    /** Newest first. */
    val periods: List<FactPeriod>,
    val rows: List<FactRow>,
)
