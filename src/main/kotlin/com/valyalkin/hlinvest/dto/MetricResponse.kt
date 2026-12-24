package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.ScorecardModel
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema

@Schema(name = "MetricDefinition", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class MetricResponse(
    @field:Schema(example = "interest_expense")
    val key: String,
    val name: String,
    @field:Schema(
        allowableValues = [
            "INCOME_STATEMENT", "BALANCE_SHEET", "CASH_FLOW", "SHARES", "FINANCIALS", "REIT", "MARKET",
        ],
    )
    val statementGroup: String,
    val sortOrder: Int,
    val shortMeaning: String,
    val explanation: String,
    val feeds: String,
    @field:ArraySchema(schema = Schema(ref = "#/components/schemas/ScorecardModel"))
    val scorecards: List<ScorecardModel>,
    @field:Schema(allowableValues = ["MONEY", "SHARES", "PER_SHARE", "PRICE", "RATIO"])
    val unitKind: String,
    val optional: Boolean,
)

@Schema(name = "MetricPage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class MetricPageResponse(
    val items: List<MetricResponse>,
    val page: PageMetadata,
)
