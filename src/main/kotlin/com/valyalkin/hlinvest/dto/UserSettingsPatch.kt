package com.valyalkin.hlinvest.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotNull

/**
 * `PATCH /api/v1/users/me` (003 R-216). A string, not the enum, so an unsupported code reaches the
 * service and gets its own reason (`unsupported-base-currency`) rather than a type mismatch.
 */
@Schema(name = "UserSettingsPatch", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class UserSettingsPatch(
    @field:NotNull
    @field:Schema(allowableValues = ["USD", "CAD"], example = "CAD", requiredMode = Schema.RequiredMode.REQUIRED)
    val baseCurrency: String?,
)
