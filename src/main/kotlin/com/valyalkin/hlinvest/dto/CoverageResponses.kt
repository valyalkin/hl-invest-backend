package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CoverageCompany
import com.valyalkin.hlinvest.model.CoverageSummary
import com.valyalkin.hlinvest.model.FactGapCount
import com.valyalkin.hlinvest.model.Page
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
    )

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
