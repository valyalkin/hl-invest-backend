package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CellStatus
import com.valyalkin.hlinvest.model.ChangeKind
import com.valyalkin.hlinvest.model.GapReason
import com.valyalkin.hlinvest.model.PeriodKind
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate
import java.util.UUID

@Schema(name = "FilingRef", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FilingRefResponse(
    @field:Schema(example = "0000200406-24-000013")
    val accessionNumber: String,
    @field:Schema(allowableValues = ["10-K", "10-K/A", "10-KT", "10-KT/A"])
    val form: String,
    val filedOn: LocalDate,
    @field:Schema(format = "uri")
    val url: String,
)

@Schema(name = "FactValue", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FactValueResponse(
    @field:Schema(description = "Exact decimal", pattern = "^-?\\d+(\\.\\d+)?$", example = "123216000000")
    val value: String,
    @field:Schema(
        description = "As reported, never converted: ISO 4217 code for money, `shares`, or `<code>/shares`",
        pattern = "^([A-Z]{3}|shares|[A-Z]{3}/shares)$",
        example = "USD",
    )
    val unit: String,
    @field:Schema(types = ["string", "null"])
    val currency: String?,
    @field:Schema(example = "us-gaap:OperatingIncomeLoss")
    val concept: String,
    @field:Schema(description = "True when taken from the fact's documented fallback")
    val fallback: Boolean,
    @field:Schema(allowableValues = ["EDGAR"], description = "Provider the value was retrieved from")
    val source: String,
    @field:Schema(
        types = ["array", "null"],
        description = "Input concepts when derived from other lines of the same filing (concept derived:<key>)",
    )
    val derivedFrom: List<String>?,
    @field:Schema(description = "ORIGINAL for the first value of a period; RESTATEMENT or SPLIT for a later one")
    val changeKind: ChangeKind,
    val filing: FilingRefResponse,
    @field:Schema(
        types = ["string", "null"],
        description = "Share facts only: the value on the share basis of asOf; null when no split applies",
        pattern = "^-?\\d+(\\.\\d+)?$",
    )
    val adjustedValue: String?,
    @field:Schema(description = "Splits of the basis class with filed date < effective <= asOf, oldest first")
    val splitsApplied: List<SplitEventResponse>,
    @field:Schema(types = ["string", "null"], example = "Class A equivalents")
    val shareClassBasis: String?,
)

@Schema(name = "FactGap", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FactGapResponse(
    val reason: GapReason,
    @field:Schema(types = ["string", "null"], example = "NON_NEGATIVE")
    val checkName: String?,
    @field:Schema(types = ["string", "null"])
    val rawValue: String?,
    @field:Schema(types = ["string", "null"])
    val rawUnit: String?,
    @field:Schema(oneOf = [FilingRefResponse::class, Void::class])
    val filing: FilingRefResponse?,
)

@Schema(
    name = "FactCell",
    additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
    description = "One fact for one period. Exactly one of `current` or `gap` is set unless `status` is UNKNOWN_AS_OF.",
)
data class FactCellResponse(
    @field:Schema(description = "Index into FactTable.periods")
    val periodIndex: Int,
    val status: CellStatus,
    @field:Schema(oneOf = [FactValueResponse::class, Void::class])
    val current: FactValueResponse?,
    @field:Schema(description = "True when an earlier value was replaced by a restatement")
    val restated: Boolean,
    @field:Schema(description = "True when an earlier value was replaced by a stock-split adjustment")
    val splitAdjusted: Boolean,
    @field:Schema(description = "Earlier values for the same period, oldest first")
    val history: List<FactValueResponse>,
    @field:Schema(oneOf = [FactGapResponse::class, Void::class])
    val gap: FactGapResponse?,
)

@Schema(name = "FactRow", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FactRowResponse(
    @field:Schema(example = "operating_income", description = "Key into /api/v1/metrics")
    val factKey: String,
    @field:Schema(
        types = ["string", "null"],
        description = "Most common concept among the row's current values; other cells come from a secondary line",
    )
    val primaryConcept: String?,
    val cells: List<FactCellResponse>,
)

@Schema(name = "FactPeriod", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FactPeriodResponse(
    val fiscalYear: Int,
    val kind: PeriodKind,
    @field:Schema(types = ["string", "null"], format = "date")
    val periodStart: LocalDate?,
    val periodEnd: LocalDate,
)

@Schema(name = "FactTable", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class FactTableResponse(
    val companyId: UUID,
    val asOf: LocalDate,
    @field:Schema(description = "True when asOf is today; gaps are included only then")
    val currentView: Boolean,
    @field:Schema(types = ["string", "null"])
    val factRulesVersion: String?,
    @field:Schema(description = "Newest first")
    val periods: List<FactPeriodResponse>,
    val rows: List<FactRowResponse>,
)
