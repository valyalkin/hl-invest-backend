package com.valyalkin.hlinvest.config

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.math.BigDecimal

/**
 * Typed, validated configuration. A missing or blank value fails startup naming the property:
 * the empty defaults exist only so a missing value reaches @NotBlank instead of a null check.
 * Bound from INVEST_AUTH_ISSUER, INVEST_AUTH_AUDIENCE, INVEST_AUTH_JWKSETURI and
 * INVEST_AUTH_CLAIMSNAMESPACE.
 */
@Validated
@ConfigurationProperties(prefix = "invest")
data class InvestProperties(
    @field:Valid val auth: Auth,
    @field:Valid val universe: Universe = Universe(),
) {
    data class Universe(
        /**
         * The worker's admission threshold (`size_threshold_usd` in universe-rules.yaml). An active
         * company below it is shown as kept by the retain rule (`sizeBuffer`, research R-103).
         */
        @field:Positive val admissionThresholdUsd: BigDecimal = BigDecimal("2000000000"),
    )

    data class Auth(
        /** Expected `iss`, with Auth0's trailing slash. */
        @field:NotBlank val issuer: String = "",
        /** Expected `aud`: the HL Invest API identifier. */
        @field:NotBlank val audience: String = "",
        /** Auth0's JWKS endpoint, fetched lazily on the first token. */
        @field:NotBlank val jwkSetUri: String = "",
        /** Prefix of the profile claims the Post-Login Action adds, e.g. `https://hl-invest/`. */
        @field:NotBlank val claimsNamespace: String = "",
    )
}
