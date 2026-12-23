package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.InactiveReason
import com.valyalkin.hlinvest.model.ScorecardModel
import com.valyalkin.hlinvest.model.SizeMeasure
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate
import java.util.UUID

@Schema(name = "Money", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class MoneyResponse(
    @field:Schema(description = "Exact decimal", pattern = "^-?\\d+(\\.\\d+)?$", example = "2628553000000.00")
    val amount: String,
    @field:Schema(pattern = "^[A-Z]{3}$", example = "USD")
    val currency: String,
)

@Schema(name = "Security", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class SecurityResponse(
    @field:Schema(ref = "#/components/schemas/ExchangeMic")
    val exchange: ExchangeMic,
    @field:Schema(example = "AAPL")
    val ticker: String,
)

@Schema(name = "CompanySummary", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CompanySummaryResponse(
    @field:Schema(example = "6b1f0c52-7d0e-4f4a-9c55-2f2a8a1d3e10")
    val id: UUID,
    @field:Schema(description = "SEC Central Index Key", example = "320193")
    val cik: Int,
    @field:Schema(example = "Apple Inc.")
    val name: String,
    @field:Schema(description = "Primary listing first")
    val listings: List<SecurityResponse>,
    @field:Schema(description = "SEC industry description", types = ["string", "null"])
    val sector: String?,
    @field:Schema(ref = "#/components/schemas/ScorecardModel")
    val scorecardModel: ScorecardModel,
    val cyclical: Boolean,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val publicFloat: MoneyResponse?,
    @field:Schema(types = ["string", "null"], format = "date")
    val publicFloatAsOf: LocalDate?,
    @field:Schema(
        description = "Provider of the float; null when publicFloat is null",
        types = ["string", "null"],
        allowableValues = ["EDGAR"],
    )
    val publicFloatSource: String?,
    val sizeUnknown: Boolean,
    @field:Schema(
        description =
            "Active company whose latest public float is below the admission threshold, kept by the " +
                "retain rule (FR-001)",
    )
    val sizeBuffer: Boolean,
    @field:Schema(
        description =
            "Number of distinct fiscal years with at least one annual fact; null before the first " +
                "fundamentals load",
        types = ["integer", "null"],
    )
    val yearsAvailable: Int?,
    @field:Schema(ref = "#/components/schemas/CompanyStatus")
    val status: CompanyStatus,
    @field:Schema(oneOf = [InactiveReason::class, Void::class], ref = "#/components/schemas/InactiveReason")
    val inactiveReason: InactiveReason?,
    @field:Schema(types = ["string", "null"], format = "date")
    val inactiveSince: LocalDate?,
    @field:Schema(
        oneOf = [MarketSnapshotResponse::class, Void::class],
        description = "Latest market measures (003); null before prices are loaded",
    )
    val market: MarketSnapshotResponse?,
    @field:Schema(description = "What the size rule measured on the latest universe run (003)")
    val sizeMeasure: SizeMeasure,
    @field:Schema(description = "Active, below the liquidity threshold, kept by the 3-month rule (003)")
    val liquidityBuffer: Boolean,
    @field:Schema(
        types = ["string", "null"],
        format = "date",
        description = "First run below the size or liquidity threshold (003); null when neither",
    )
    val belowSince: LocalDate?,
)

@Schema(name = "CompanySummaryPage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class CompanySummaryPageResponse(
    val items: List<CompanySummaryResponse>,
    val page: PageMetadata,
)
