package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.UniverseChange
import com.valyalkin.hlinvest.model.UniverseChangeKind
import com.valyalkin.hlinvest.model.UniverseChangePage
import com.valyalkin.hlinvest.model.UniverseChangeRule
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate
import java.util.UUID

@Schema(name = "UniverseChange", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class UniverseChangeResponse(
    @field:Schema(description = "SEC Central Index Key", example = "1652044")
    val cik: Int,
    @field:Schema(types = ["string", "null"], format = "uuid", description = "Null for a never-admitted company")
    val companyId: UUID?,
    val name: String,
    @field:Schema(ref = "#/components/schemas/UniverseChangeKind")
    val kind: UniverseChangeKind,
    @field:Schema(oneOf = [UniverseChangeRule::class, Void::class])
    val rule: UniverseChangeRule?,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class], description = "What the rule measured, USD")
    val measuredValue: MoneyResponse?,
    @field:Schema(oneOf = [MoneyResponse::class, Void::class])
    val threshold: MoneyResponse?,
    @field:Schema(types = ["string", "null"], format = "date", description = "For the KEPT_* and DROPPED kinds")
    val belowSince: LocalDate?,
)

@Schema(name = "UniverseChangePage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class UniverseChangePageResponse(
    @field:Schema(
        types = ["string", "null"],
        format = "uuid",
        description = "The universe run listed; null before the first succeeded run",
    )
    val jobRunId: UUID?,
    val items: List<UniverseChangeResponse>,
    val page: PageMetadata,
)

fun UniverseChange.toResponse(): UniverseChangeResponse =
    UniverseChangeResponse(
        cik = cik,
        companyId = companyId,
        name = name,
        kind = kind,
        rule = rule,
        measuredValue = measuredValue?.toResponse(),
        threshold = threshold?.toResponse(),
        belowSince = belowSince,
    )

fun UniverseChangePage.toResponse(): UniverseChangePageResponse =
    UniverseChangePageResponse(jobRunId, page.items.map { it.toResponse() }, page.toMetadata())
