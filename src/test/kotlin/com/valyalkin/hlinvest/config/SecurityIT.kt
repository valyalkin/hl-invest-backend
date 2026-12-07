package com.valyalkin.hlinvest.config

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.JwtTestTokens
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import java.util.stream.Stream

/**
 * SC-003 / research R-005, against the real decoder and a WireMock JWKS: every rejection is a
 * traceable 401 problem on every operation, and none of them creates a user row.
 */
class SecurityIT : AbstractIntegrationTest() {
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("rejectedTokens")
    fun `an unusable token is a 401 problem and writes nothing`(
        method: String,
        path: String,
        // Only names the case in the test report.
        @Suppress("UnusedParameter") case: String,
        token: String?,
    ) {
        var requestId: String? = null
        client
            .method(HttpMethod.valueOf(method))
            .uri(path)
            .apply { token?.let { header(HttpHeaders.AUTHORIZATION, "Bearer $it") } }
            .exchange()
            .expectStatus()
            .isUnauthorized()
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectHeader()
            .value(HttpHeaders.CONTENT_TYPE) { assertThat(it).containsIgnoringCase("charset=utf-8") }
            .expectHeader()
            .value(HttpHeaders.WWW_AUTHENTICATE) { assertThat(it).startsWith("Bearer") }
            .expectHeader()
            .value("X-Request-Id") { requestId = it }
            .expectBody()
            .jsonPath("$.type")
            .isEqualTo("urn:problem:hl-invest:unauthenticated")
            .jsonPath("$.status")
            .isEqualTo(401)
            .jsonPath("$.traceId")
            .value<String> { assertThat(it).isNotBlank().isEqualTo(requestId) }

        assertThat(jdbcTemplate.queryForObject("select count(*) from users", Int::class.java)).isZero()
    }

    @Test
    fun `a valid token is accepted on every operation`() {
        client
            .put()
            .uri(ME)
            .header(HttpHeaders.AUTHORIZATION, bearer())
            .exchange()
            .expectStatus()
            .isCreated()
        listOf(JOBS, RUNS).forEach { path ->
            client
                .get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .exchange()
                .expectStatus()
                .isOk()
        }
    }

    @Test
    fun `only the probes are reachable without a token`() {
        listOf("/healthz", "/readyz").forEach { path ->
            client
                .get()
                .uri(path)
                .exchange()
                .expectStatus()
                .isOk()
        }
        // The docs and a direct /error need a token like the API (Constitution V, research R-006).
        listOf("/api/v3/api-docs", "/api/v3/api-docs.yaml", "/error").forEach { path ->
            client
                .get()
                .uri(path)
                .exchange()
                .expectStatus()
                .isUnauthorized()
        }
    }

    @Test
    fun `Swagger UI is not served`() {
        client
            .get()
            .uri("/api/swagger-ui.html")
            .header(HttpHeaders.AUTHORIZATION, bearer())
            .exchange()
            .expectStatus()
            .isNotFound()
    }

    companion object {
        private const val ME = "/api/v1/users/me"
        private const val JOBS = "/api/v1/jobs"
        private const val RUNS = "/api/v1/jobs/3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18/runs"

        @JvmStatic
        fun rejectedTokens(): Stream<Arguments> {
            val tokens =
                listOf(
                    "no token" to null,
                    "malformed" to JwtTestTokens.MALFORMED,
                    "expired" to JwtTestTokens.expired(),
                    "wrong issuer" to JwtTestTokens.wrongIssuer(),
                    "wrong audience" to JwtTestTokens.wrongAudience(),
                    "missing aud" to JwtTestTokens.missingAudience(),
                    "unknown signing key" to JwtTestTokens.signedByUnknownKey(),
                    "missing sub" to JwtTestTokens.missingSubject(),
                    "blank sub" to JwtTestTokens.blankSubject(),
                )
            val operations = listOf("PUT" to ME, "GET" to JOBS, "GET" to RUNS)
            return operations
                .flatMap { (method, path) -> tokens.map { (case, token) -> Arguments.of(method, path, case, token) } }
                .stream()
        }
    }
}
