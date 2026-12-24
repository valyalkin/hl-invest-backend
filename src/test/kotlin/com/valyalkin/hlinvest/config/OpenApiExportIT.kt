package com.valyalkin.hlinvest.config

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Exports the running document to contracts/api.yaml (the file the frontend generates its types
 * from) and asserts it matches the design contract specs/001-platform-foundation/contracts/openapi.yaml
 * in paths, outcomes and schemas. The docs need a token (research R-006), so every call sends one.
 */
class OpenApiExportIT : AbstractIntegrationTest() {
    private fun document(): Map<String, Any> {
        var document = emptyMap<String, Any>()
        getJson(alice, "/api/v3/api-docs")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$")
            .value<Map<String, Any>> { document = it }
        return document
    }

    @Test
    fun `the document is exported to contracts api yaml`() {
        val yaml =
            getJson(alice, "/api/v3/api-docs.yaml")
                .expectStatus()
                .isOk()
                .expectBody(String::class.java)
                .returnResult()
                .responseBody

        requireNotNull(yaml) { "the OpenAPI document was empty" }
        val target = Path.of("contracts", "api.yaml")
        Files.createDirectories(target.parent)
        Files.writeString(target, yaml)

        assertThat(yaml).contains("openapi: 3.1.0", "title: HL Invest API", "/api/v1/users/me", "/api/v1/jobs")
    }

    @Test
    fun `every operation documents exactly its outcomes and nothing else is published`() {
        @Suppress("UNCHECKED_CAST")
        val paths = document().getValue("paths") as Map<String, Map<String, Map<String, Any>>>

        assertThat(paths.keys).containsExactlyInAnyOrder(*OPERATIONS.keys.map { it.split(' ')[1] }.toTypedArray())
        OPERATIONS.forEach { (key, expected) ->
            val (method, path) = key.split(' ')
            val operation = paths.getValue(path).getValue(method)
            assertThat(operation["operationId"]).describedAs(key).isEqualTo(expected.first)

            @Suppress("UNCHECKED_CAST")
            val codes = (operation["responses"] as Map<String, Any>).keys.map(String::toInt)
            assertThat(codes).describedAs(key).containsExactlyInAnyOrderElementsOf(expected.second)
        }
    }

    @Test
    fun `the users operation and the UserProfile schema match the contract`() {
        val operation = "$.paths['/api/v1/users/me'].put"
        getJson(alice, "/api/v3/api-docs")
            .expectBody()
            .jsonPath("$operation.responses.201.headers.Location")
            .exists()
            .jsonPath("$operation.parameters")
            .doesNotExist()
            .jsonPath("$operation.requestBody")
            .doesNotExist()
            .jsonPath("$.components.schemas.UserProfile.required")
            .value<List<String>> {
                assertThat(it).containsExactlyInAnyOrder(
                    "id",
                    "displayName",
                    "email",
                    "avatarUrl",
                    "baseCurrency",
                    "firstSeenAt",
                    "lastSeenAt",
                )
            }.jsonPath("$.components.schemas.UserProfile.properties.auth0Subject")
            .doesNotExist()
            .jsonPath("$.components.schemas.BaseCurrency.enum")
            .value<List<String>> { assertThat(it).containsExactly("USD", "CAD") }
            .jsonPath("$.components.examples.ProfileFirstVisit.value.baseCurrency")
            .isEqualTo("USD")
            .jsonPath("$.components.schemas.Problem.properties.traceId")
            .exists()
            .jsonPath("$.components.securitySchemes.bearerAuth.scheme")
            .isEqualTo("bearer")
            .jsonPath("$.components.schemas.ProblemDetail")
            .doesNotExist()
    }

    @Test
    fun `the jobs operations and schemas match the contract`() {
        val runs = "$.paths['/api/v1/jobs/{jobId}/runs'].get"
        getJson(alice, "/api/v3/api-docs")
            .expectBody()
            .jsonPath("$runs.parameters[?(@.name == 'jobId')].schema.format")
            .isEqualTo("uuid")
            .jsonPath("$.paths['/api/v1/jobs'].get.parameters[?(@.name == 'size')].schema.maximum")
            .isEqualTo(50)
            .jsonPath("$runs.parameters[?(@.name == 'size')].schema.maximum")
            .isEqualTo(20)
            .jsonPath("$.components.schemas.JobStatus.required")
            .value<List<String>> {
                assertThat(it).containsExactlyInAnyOrder(
                    "id",
                    "name",
                    "displayName",
                    "staleAfter",
                    "stale",
                    "latestRun",
                    "lastSuccessfulRun",
                )
            }.jsonPath("$.components.schemas.JobRun.required.length()")
            // 003 added outcomeDetail and providerCalls: always present, null when not applicable.
            .isEqualTo(10)
            .jsonPath("$.components.schemas.JobRun.properties.outcomeDetail.enum")
            .value<List<String?>> {
                assertThat(it).contains("BUDGET_REACHED", "NO_PROVIDER_KEY", "OVER_HALF_BUDGET")
            }.jsonPath("$.components.schemas.RunCounts.required.length()")
            .isEqualTo(3)
            .jsonPath("$.components.schemas.PageMetadata.required.length()")
            .isEqualTo(4)
            .jsonPath("$.components.schemas.JobStatusPage.required.length()")
            .isEqualTo(2)
            .jsonPath("$.components.schemas.JobRunPage.required.length()")
            .isEqualTo(2)
            .jsonPath("$.components.schemas.JobRunStatus.enum")
            .value<List<String>> { assertThat(it).containsExactly("RUNNING", "SUCCEEDED", "FAILED", "TIMED_OUT") }
            .jsonPath("$.components.examples.JobsHealthy.value.items[0].id")
            .isEqualTo("3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18")
            .jsonPath("$.components.examples.HeartbeatRuns")
            .exists()
            .jsonPath("$.components.responses.NotFound.content['application/problem+json'].example.details.resource")
            .isEqualTo("job")
            .jsonPath("$.components.responses.BadRequest")
            .exists()
    }

    @Test
    fun `the companies operation and schemas match the 002 contract`() {
        val list = "$.paths['/api/v1/companies'].get"
        getJson(alice, "/api/v3/api-docs")
            .expectBody()
            .jsonPath("$list.parameters[*].name")
            .value<List<String>> {
                assertThat(it).containsExactly(
                    "q",
                    "exchange",
                    "scorecardModel",
                    "cyclical",
                    "status",
                    "sort",
                    "page",
                    "size",
                )
            }.jsonPath("$list.parameters[?(@.name == 'size')].schema.maximum")
            .isEqualTo(100)
            .jsonPath("$list.parameters[?(@.name == 'size')].schema.default")
            .isEqualTo(50)
            .jsonPath("$list.parameters[?(@.name == 'q')].schema.maxLength")
            .isEqualTo(64)
            .jsonPath("$list.parameters[?(@.name == 'sort')].schema.enum[*]")
            .value<List<String>> {
                // 002's four values first and unchanged; 003 adds the market sorts (additive).
                assertThat(it).containsExactly(
                    "name,asc",
                    "name,desc",
                    "publicFloat,desc",
                    "publicFloat,asc",
                    "drawdown,asc",
                    "drawdown,desc",
                    "marketCap,desc",
                    "marketCap,asc",
                    "enterpriseValue,desc",
                    "enterpriseValue,asc",
                )
            }.jsonPath("$.components.schemas.CompanySummary.required")
            .value<List<String>> {
                assertThat(it).containsExactlyInAnyOrder(
                    "id",
                    "cik",
                    "name",
                    "listings",
                    "scorecardModel",
                    "cyclical",
                    "status",
                    "sizeUnknown",
                )
            }.jsonPath("$.components.schemas.Money.properties.amount.type")
            .isEqualTo("string")
            .jsonPath("$.components.schemas.ScorecardModel.enum")
            .value<List<String>> { assertThat(it).containsExactly("GENERAL", "BANK", "INSURANCE", "REIT") }
            // 002's five reasons plus 003's BELOW_LIQUIDITY_THRESHOLD (additive).
            .jsonPath("$.components.schemas.InactiveReason.enum.length()")
            .isEqualTo(6)
            .jsonPath("$.components.examples.CompanyPageApple.value.items[0].cik")
            .isEqualTo(320193)
    }

    private companion object {
        val OPERATIONS =
            mapOf(
                "put /api/v1/users/me" to ("ensureMyProfile" to listOf(200, 201, 401, 500, 503)),
                "get /api/v1/jobs" to ("listJobs" to listOf(200, 400, 401, 500, 503)),
                "get /api/v1/jobs/{jobId}/runs" to ("listJobRuns" to listOf(200, 400, 401, 404, 500, 503)),
                "get /api/v1/companies" to ("listCompanies" to listOf(200, 400, 401, 500, 503)),
                "get /api/v1/companies/{companyId}" to ("getCompany" to listOf(200, 400, 401, 404, 500, 503)),
                "get /api/v1/companies/{companyId}/facts" to
                    ("getCompanyFacts" to listOf(200, 400, 401, 404, 422, 500, 503)),
                "get /api/v1/companies/{companyId}/market-measures" to
                    ("getCompanyMarketMeasures" to listOf(200, 400, 401, 404, 422, 500, 503)),
                "get /api/v1/listings/{listingId}/prices" to
                    ("getListingPrices" to listOf(200, 400, 401, 404, 422, 500, 503)),
                "get /api/v1/universe-changes" to ("listUniverseChanges" to listOf(200, 400, 401, 500, 503)),
                "get /api/v1/metrics" to ("listMetrics" to listOf(200, 400, 401, 500, 503)),
                "get /api/v1/coverage" to ("getCoverage" to listOf(200, 401, 500, 503)),
                "get /api/v1/coverage/companies" to ("listCoverageCompanies" to listOf(200, 400, 401, 500, 503)),
                "get /api/v1/coverage/listings" to ("listCoverageListings" to listOf(200, 400, 401, 500, 503)),
                "get /healthz" to ("liveness" to listOf(200)),
                "get /readyz" to ("readiness" to listOf(200, 503)),
            )
    }
}
