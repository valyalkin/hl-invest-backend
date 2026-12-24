package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CoverageCompany
import com.valyalkin.hlinvest.model.CoverageListing
import com.valyalkin.hlinvest.model.CoverageSummary
import com.valyalkin.hlinvest.model.FactGapCount
import com.valyalkin.hlinvest.model.FxCoverage
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.model.PriceCoverageSummary
import com.valyalkin.hlinvest.model.ScorecardModel
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Schema(name = "FactGapCount", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FactGapCountResponse(
    @field:Schema(example = "interest_expense")
    val factKey: String,
    val notReported: Int,
    val noMappedLine: Int,
    val failedCheck: Int,
)

@Schema(name = "CoverageSummary", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CoverageSummaryResponse(
    @field:Schema(
        description = "False until the first fundamentals load; counts are then 0 and must not be shown as results",
    )
    val loaded: Boolean,
    val activeCompanies: Int,
    @field:Schema(description = "Every core fact of the company's scorecard has >= 10 fiscal years")
    val companiesWithTenYears: Int,
    val shortHistoryCompanies: Int,
    val staleCompanies: Int,
    val sizeUnknownCompanies: Int,
    @field:Schema(description = "Ordered by total gaps, descending")
    val gapsByFact: List<FactGapCountResponse>,
    @field:Schema(types = ["string", "null"], format = "date-time")
    val computedAt: Instant?,
    @field:Schema(description = "003: price coverage over the live listings of active companies")
    val prices: PriceCoverageResponse,
    @field:Schema(description = "003: how current the ECB rates are")
    val fx: FxCoverageResponse,
)

@Schema(name = "PriceCoverage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class PriceCoverageResponse(
    val listings: Int,
    @field:Schema(description = "History loaded, with at least one bar")
    val withPrices: Int,
    @field:Schema(description = "At least 10 years of bars, or every bar since the class first traded")
    val tenYearsOrSinceListing: Int,
    @field:Schema(description = "Last valid bar more than 3 trading days behind the latest trading day")
    val stale: Int,
    val withGaps: Int,
    val failedBars: Int,
    val corrections30d: Int,
    val splitMismatches: Int,
    val historyLoading: Int,
    @field:Schema(types = ["string", "null"], format = "date")
    val latestTradingDay: LocalDate?,
)

@Schema(name = "FxCoverage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FxCoverageResponse(
    @field:Schema(types = ["string", "null"], format = "date")
    val latestRateDate: LocalDate?,
    @field:Schema(description = "No ECB rate in the last 5 days: base-currency amounts show as unavailable")
    val stale: Boolean,
)

@Schema(name = "CoverageListing", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CoverageListingResponse(
    val listingId: UUID,
    val companyId: UUID,
    @field:Schema(example = "Example Holdings Corp")
    val companyName: String,
    val security: SecurityResponse,
    @field:Schema(allowableValues = ["LOADING", "LOADED", "NOT_IN_PRICE_PROVIDER"])
    val historyStatus: String,
    @field:Schema(types = ["string", "null"], format = "date")
    val firstBarDate: LocalDate?,
    @field:Schema(types = ["string", "null"], format = "date")
    val lastValidBarDate: LocalDate?,
    @field:Schema(types = ["string", "null"], example = "19.9", description = "Years of bars, 1 decimal")
    val years: String?,
    val gapDays: Int,
    val failedBars: Int,
    val corrections30d: Int,
    val splitMismatch: Boolean,
)

@Schema(name = "CoverageListingPage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CoverageListingPageResponse(
    val items: List<CoverageListingResponse>,
    val page: PageMetadata,
)

@Schema(name = "CoverageCompany", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CoverageCompanyResponse(
    val companyId: UUID,
    @field:Schema(example = "Example Holdings Corp")
    val name: String,
    val primaryListing: SecurityResponse,
    @field:Schema(ref = "#/components/schemas/ScorecardModel")
    val scorecardModel: ScorecardModel,
    @field:Schema(description = "Fewest fiscal years over the scorecard's core facts")
    val minCoreYears: Int,
    val gapCount: Int,
    @field:Schema(types = ["string", "null"], format = "date")
    val lastFiscalYearEnd: LocalDate?,
    @field:Schema(types = ["string", "null"], format = "date")
    val lastAnnualFiledOn: LocalDate?,
    val stale: Boolean,
)

@Schema(name = "CoverageCompanyPage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CoverageCompanyPageResponse(
    val items: List<CoverageCompanyResponse>,
    val page: PageMetadata,
)

fun FactGapCount.toResponse(): FactGapCountResponse =
    FactGapCountResponse(factKey, notReported, noMappedLine, failedCheck)

fun CoverageSummary.toResponse(): CoverageSummaryResponse =
    CoverageSummaryResponse(
        loaded = loaded,
        activeCompanies = activeCompanies,
        companiesWithTenYears = companiesWithTenYears,
        shortHistoryCompanies = shortHistoryCompanies,
        staleCompanies = staleCompanies,
        sizeUnknownCompanies = sizeUnknownCompanies,
        gapsByFact = gapsByFact.map { it.toResponse() },
        computedAt = computedAt,
        prices = (prices ?: EMPTY_PRICES).toResponse(),
        fx = (fx ?: FxCoverage(null, true)).toResponse(),
    )

private val EMPTY_PRICES = PriceCoverageSummary(0, 0, 0, 0, 0, 0, 0, 0, 0, null)

fun PriceCoverageSummary.toResponse(): PriceCoverageResponse =
    PriceCoverageResponse(
        listings = listings,
        withPrices = withPrices,
        tenYearsOrSinceListing = tenYearsOrSinceListing,
        stale = stale,
        withGaps = withGaps,
        failedBars = failedBars,
        corrections30d = corrections30d,
        splitMismatches = splitMismatches,
        historyLoading = historyLoading,
        latestTradingDay = latestTradingDay,
    )

fun FxCoverage.toResponse(): FxCoverageResponse = FxCoverageResponse(latestRateDate, stale)

fun CoverageListing.toResponse(): CoverageListingResponse =
    CoverageListingResponse(
        listingId = listingId,
        companyId = companyId,
        companyName = companyName,
        security = security.toResponse(),
        historyStatus = historyStatus,
        firstBarDate = firstBarDate,
        lastValidBarDate = lastValidBarDate,
        years = years?.toPlainString(),
        gapDays = gapDays,
        failedBars = failedBars,
        corrections30d = corrections30d,
        splitMismatch = splitMismatch,
    )

fun Page<CoverageListing>.toCoverageListingPage(): CoverageListingPageResponse =
    CoverageListingPageResponse(items.map { it.toResponse() }, toMetadata())

fun CoverageCompany.toResponse(): CoverageCompanyResponse =
    CoverageCompanyResponse(
        companyId = companyId,
        name = name,
        primaryListing = primaryListing.toResponse(),
        scorecardModel = scorecardModel,
        minCoreYears = minCoreYears,
        gapCount = gapCount,
        lastFiscalYearEnd = lastFiscalYearEnd,
        lastAnnualFiledOn = lastAnnualFiledOn,
        stale = stale,
    )

fun Page<CoverageCompany>.toCoveragePage(): CoverageCompanyPageResponse =
    CoverageCompanyPageResponse(items.map { it.toResponse() }, toMetadata())
