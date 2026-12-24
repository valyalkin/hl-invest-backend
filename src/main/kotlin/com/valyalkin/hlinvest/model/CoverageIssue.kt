package com.valyalkin.hlinvest.model

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** A coverage problem an active company can have (002 FR-021, data-model.md "Derived by the backend"). */
enum class CoverageIssue {
    /** Some core fact of its scorecard has fewer than 10 fiscal years. */
    SHORT_HISTORY,

    /** At least one applicable fact has a gap. */
    GAPS,

    /** No new annual report by `fundamentals_stale_after`. */
    STALE,

    /** No public float, so its size is unknown. */
    SIZE_UNKNOWN,
}

/** Gaps of one fact over active companies, by reason. */
data class FactGapCount(
    val factKey: String,
    val notReported: Int,
    val noMappedLine: Int,
    val failedCheck: Int,
) {
    val total: Int get() = notReported + noMappedLine + failedCheck
}

/** The Coverage section of Data status. `loaded` is false until the first fundamentals load. */
data class CoverageSummary(
    val loaded: Boolean,
    val activeCompanies: Int,
    val companiesWithTenYears: Int,
    val shortHistoryCompanies: Int,
    val staleCompanies: Int,
    val sizeUnknownCompanies: Int,
    val gapsByFact: List<FactGapCount>,
    val computedAt: Instant?,
    /** 003 US5: price coverage and ECB rate freshness; set by the service. */
    val prices: PriceCoverageSummary? = null,
    val fx: FxCoverage? = null,
)

/** One row of a coverage drill-down list. */
data class CoverageCompany(
    val companyId: UUID,
    val name: String,
    val primaryListing: Listing,
    val scorecardModel: ScorecardModel,
    val minCoreYears: Int,
    val gapCount: Int,
    val lastFiscalYearEnd: LocalDate?,
    val lastAnnualFiledOn: LocalDate?,
    val stale: Boolean,
)
