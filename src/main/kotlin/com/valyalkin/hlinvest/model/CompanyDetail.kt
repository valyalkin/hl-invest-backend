package com.valyalkin.hlinvest.model

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class FormerTicker(
    val ticker: String,
    val validFrom: LocalDate,
    val validTo: LocalDate,
)

/** A listing with its history, for the company page (data-model.md `listings`). */
data class ListingDetail(
    val id: UUID,
    val listing: Listing,
    val currency: String,
    val primary: Boolean,
    val listedFrom: LocalDate,
    val delistedOn: LocalDate?,
    val formerTickers: List<FormerTicker>,
)

/** A company row with the columns only its own page shows. */
data class CompanyRecord(
    val company: Company,
    val formerNames: List<String>,
    val country: String,
    val reportingStandard: String,
    val sicCode: Int?,
    val fiscalYearEnd: String?,
    val universeRulesVersion: String,
    val factRulesVersion: String?,
    val firstSeenAt: Instant,
    val factsLoadedAt: Instant?,
)

/** The company page header: the list summary plus what only the page shows. */
data class CompanyDetail(
    val summary: CompanySummary,
    val listingDetails: List<ListingDetail>,
    val formerNames: List<String>,
    val country: String,
    val reportingStandard: String,
    val sicCode: Int?,
    /** `MMDD` as the SEC gives it. */
    val fiscalYearEnd: String?,
    val universeRulesVersion: String,
    val factRulesVersion: String?,
    val firstSeenAt: Instant,
    val factsLoadedAt: Instant?,
) {
    val secFilingsUrl: String
        get() =
            "https://www.sec.gov/cgi-bin/browse-edgar?action=getcompany&CIK=" +
                summary.company.cik
                    .toString()
                    .padStart(CIK_DIGITS, '0') + "&type=10-K"

    private companion object {
        const val CIK_DIGITS = 10
    }
}

/** A `fact_definitions` row: one entry of the Metrics guide. */
data class MetricDefinition(
    val key: String,
    val name: String,
    val statementGroup: String,
    val sortOrder: Int,
    val shortMeaning: String,
    val explanation: String,
    val feeds: String,
    val scorecards: List<ScorecardModel>,
    val unitKind: String,
    val optional: Boolean,
)
