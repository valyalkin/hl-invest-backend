package com.valyalkin.hlinvest.config

import com.valyalkin.hlinvest.error.ProblemCodes
import com.valyalkin.hlinvest.error.ProblemDetailFactory
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.servers.Server
import io.swagger.v3.oas.models.tags.Tag
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * The OpenAPI document at /api/v3/api-docs. OpenApiExportIT writes it to contracts/api.yaml,
 * which the frontend generates its types from; contracts/openapi.yaml in the spec is the target.
 */
@Configuration
class OpenApiConfig {
    @Bean
    fun openApi(): OpenAPI =
        OpenAPI()
            .info(
                Info()
                    .title("HL Invest API")
                    .version("1.2.0")
                    .description(DESCRIPTION),
            )
            // Relative, so the exported contract does not change with the test's random port.
            .servers(listOf(Server().url("/").description("Same host as the web app; the backend serves /api")))
            .tags(
                listOf(
                    Tag().name(TAG_USERS).description("The signed-in user's own record"),
                    Tag()
                        .name(TAG_JOBS)
                        .description("Scheduled worker jobs and their runs (shared system data, read-only to users)"),
                    Tag()
                        .name(TAG_COMPANIES)
                        .description("The US company universe (shared data, read-only to users)"),
                    Tag()
                        .name(TAG_MARKET)
                        .description("Prices, drawdown, market cap and enterprise value (shared data, read-only)"),
                    Tag()
                        .name(TAG_UNIVERSE)
                        .description(
                            "What each universe run admitted, kept, dropped or refused (shared data, read-only)",
                        ),
                    Tag()
                        .name(TAG_METRICS)
                        .description("Plain-language definitions of every financial fact (the Metrics guide)"),
                    Tag()
                        .name(TAG_COVERAGE)
                        .description("How complete and current the loaded fundamentals are (shared data, read-only)"),
                    Tag()
                        .name(TAG_OPERATIONS)
                        .description("Unversioned probes for the platform (not routed through the ingress)"),
                ),
            ).components(OpenApiComponents.components())
            .paths(OpenApiProbes.probePaths())
            .addSecurityItem(SecurityRequirement().addList(BEARER_SCHEME))

    /**
     * Every property of the response schemas is non-null in Kotlin, so all of them are
     * required in the contract. Without this the frontend's generated types would make every
     * response field optional. [OPTIONAL_PROPERTIES] lists the fields a later feature added as
     * optional, so a client generated from the earlier contract keeps working (additive change).
     */
    @Bean
    fun requiredResponseFields(): OpenApiCustomizer =
        OpenApiCustomizer { openApi ->
            openApi.components?.schemas.orEmpty().forEach { (name, schema) ->
                if (name in FULLY_REQUIRED_SCHEMAS) {
                    val optional = OPTIONAL_PROPERTIES[name].orEmpty()
                    schema.required =
                        schema.properties
                            .orEmpty()
                            .keys
                            .filterNot { it in optional }
                }
            }
        }

    companion object {
        private val FULLY_REQUIRED_SCHEMAS =
            setOf(
                "UserProfile",
                "JobStatus",
                "JobRun",
                "RunCounts",
                "PageMetadata",
                "JobStatusPage",
                "JobRunPage",
                "Money",
                "Security",
                "CompanySummary",
                "CompanySummaryPage",
                "CompanyDetail",
                "Listing",
                "FormerTicker",
                "FilingRef",
                "FactValue",
                "FactGap",
                "FactCell",
                "FactRow",
                "FactPeriod",
                "FactTable",
                "MetricDefinition",
                "MetricPage",
                "CoverageSummary",
                "FactGapCount",
                "CoverageCompany",
                "CoverageCompanyPage",
                "PriceCoverage",
                "FxCoverage",
                "CoverageListing",
                "CoverageListingPage",
                "MarketSnapshot",
                "EnterpriseValue",
                "ListingMeasures",
                "CompanyMarketMeasures",
                "SplitEvent",
                "PricePoint",
                "PriceSeries",
                "PrimaryChange",
                "UniverseChange",
                "UniverseChangePage",
            )

        /** Optional in 002's contracts/openapi.yaml (added later, or nullable there). */
        private val OPTIONAL_PROPERTIES =
            mapOf(
                "JobRun" to setOf("ruleSetVersion"),
                "CompanySummary" to
                    setOf(
                        "sector",
                        "publicFloat",
                        "publicFloatAsOf",
                        "publicFloatSource",
                        "sizeBuffer",
                        "yearsAvailable",
                        "inactiveReason",
                        "inactiveSince",
                        "market",
                        "sizeMeasure",
                        "liquidityBuffer",
                        "belowSince",
                    ),
                "CompanyDetail" to
                    setOf(
                        "sector",
                        "publicFloat",
                        "publicFloatAsOf",
                        "publicFloatSource",
                        "sizeBuffer",
                        "yearsAvailable",
                        "inactiveReason",
                        "inactiveSince",
                        "sicCode",
                        "fiscalYearEnd",
                        "factRulesVersion",
                        "factsLoadedAt",
                        "secFilingsUrl",
                        "market",
                        "sizeMeasure",
                        "liquidityBuffer",
                        "belowSince",
                    ),
                // 003 added every field after formerTickers: optional, so 002 clients keep working.
                "Listing" to
                    setOf(
                        "delistedOn",
                        "securityType",
                        "shareClass",
                        "latestClose",
                        "latestCloseDate",
                        "adtv",
                        "adtvAsOf",
                        "adtvRulesVersion",
                        "primaryReason",
                        "historyStatus",
                        "primaryHistory",
                    ),
                "PrimaryChange" to setOf("previousAdtv", "newAdtv"),
                "UniverseChange" to setOf("companyId", "rule", "measuredValue", "threshold", "belowSince"),
                "MarketSnapshot" to setOf("closeConverted", "marketCapConverted", "adtvConverted"),
                "ListingMeasures" to setOf("closeConverted", "adtvConverted"),
                "CompanyMarketMeasures" to setOf("marketCapConverted"),
                "EnterpriseValue" to setOf("converted"),
                "FactValue" to setOf("currency", "derivedFrom", "adjustedValue", "splitsApplied", "shareClassBasis"),
                "FactGap" to setOf("checkName", "rawValue", "rawUnit", "filing"),
                "FactCell" to setOf("current", "restated", "splitAdjusted", "history", "gap"),
                "FactRow" to setOf("primaryConcept"),
                "FactPeriod" to setOf("periodStart"),
                // 003 US5 added the price and FX blocks.
                "CoverageSummary" to setOf("shortHistoryCompanies", "computedAt", "prices", "fx"),
                "CoverageCompany" to setOf("scorecardModel", "lastFiscalYearEnd", "lastAnnualFiledOn"),
            )

        const val BEARER_SCHEME = "bearerAuth"
        const val TAG_USERS = "Users"
        const val TAG_OPERATIONS = "Operations"
        const val TAG_JOBS = "Jobs"
        const val TAG_COMPANIES = "Companies"
        const val TAG_MARKET = "Market"
        const val TAG_UNIVERSE = "Universe"
        const val TAG_METRICS = "Metrics"
        const val TAG_COVERAGE = "Coverage"
        const val PROBLEM_SCHEMA = "Problem"
        const val FIELD_VIOLATION_SCHEMA = "FieldViolation"
        const val HEALTH_SCHEMA = "HealthStatus"
        const val REQUEST_ID_HEADER = "X-Request-Id"
        const val REQUEST_ID_HEADER_REF = "#/components/headers/X-Request-Id"

        internal val PROBLEM_TYPES =
            listOf(
                ProblemCodes.UNAUTHENTICATED,
                ProblemCodes.ACCESS_DENIED,
                ProblemCodes.BAD_REQUEST,
                ProblemCodes.NOT_FOUND,
                ProblemCodes.CONFLICT,
                ProblemCodes.UNPROCESSABLE_ENTITY,
                ProblemCodes.INTERNAL_ERROR,
                ProblemCodes.SERVICE_UNAVAILABLE,
            ).map { ProblemDetailFactory.TYPE_PREFIX + it }

        private val DESCRIPTION =
            """
            Backend for HL Invest, an investment decision-support app. Every business endpoint is
            versioned under `/api/v{N}` and requires an Auth0 access token for the HL Invest API audience. Every error is RFC 9457
            `application/problem+json` with a stable `type` URN and a `traceId`.
            """.trimIndent()
    }
}
