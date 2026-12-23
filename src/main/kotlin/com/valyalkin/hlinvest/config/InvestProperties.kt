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
    @field:Valid val market: Market = Market(),
) {
    /** Mirrors of the worker's market-rules.yaml values the read side needs (003). */
    data class Market(
        /** `stale_trading_days`: a price is stale after this many trading days without a valid bar. */
        @field:Positive val staleTradingDays: Int = 3,
        /** `drawdown_window_days`: the 52-week window, `[asOf - 364, asOf]` (research R-209). */
        @field:Positive val highWindowDays: Long = 364,
        /** `fx_stale_days`: an ECB rate older than this many days is not used for conversion (R-215). */
        @field:Positive val fxStaleDays: Int = 5,
    )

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
