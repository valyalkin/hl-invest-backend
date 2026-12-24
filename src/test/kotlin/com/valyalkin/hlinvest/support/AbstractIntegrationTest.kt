package com.valyalkin.hlinvest.support

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.okJson
import com.github.tomakehurst.wiremock.core.WireMockConfiguration
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.client.RestTestClient
import org.testcontainers.postgresql.PostgreSQLContainer

/**
 * The real application on a random port, against one shared Postgres 17.7 container, with the
 * Auth0 JWKS served by WireMock.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import(TestClockConfig::class)
abstract class AbstractIntegrationTest {
    @Autowired
    protected lateinit var client: RestTestClient

    @Autowired
    protected lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    fun resetState() {
        // Never `jobs` or `fact_definitions`: reference data seeded by migrations. `companies`
        // cascades to listings, ticker history, filings, facts, gaps and coverage, and (003) to
        // every price, measure and universe-change table; trading_days and fx_rates stand alone.
        jdbcTemplate.execute("TRUNCATE users, job_runs, companies, trading_days, fx_rates CASCADE")
        wireMock.resetAll()
        wireMock.stubFor(get(JwtTestTokens.JWKS_PATH).willReturn(okJson(JwtTestTokens.jwksJson)))
    }

    protected fun bearer(token: String = JwtTestTokens.token()): String = "Bearer $token"

    /** A valid token for [subject]; the two named users make ownership tests read naturally. */
    protected fun tokenFor(subject: String): String = JwtTestTokens.token(subject = subject)

    protected val alice: String get() = tokenFor(ALICE)
    protected val bob: String get() = tokenFor(BOB)

    protected fun RestTestClient.RequestHeadersSpec<*>.auth(token: String) =
        header(HttpHeaders.AUTHORIZATION, "Bearer $token")

    protected fun getJson(
        token: String,
        uri: String,
    ): RestTestClient.ResponseSpec =
        client
            .get()
            .uri(uri)
            .auth(token)
            .exchange()

    protected fun sendJson(
        token: String,
        method: String,
        uri: String,
        json: String,
    ): RestTestClient.ResponseSpec =
        client
            .method(HttpMethod.valueOf(method))
            .uri(uri)
            .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            .contentType(MediaType.APPLICATION_JSON)
            .body(json)
            .exchange()

    protected fun delete(
        token: String,
        uri: String,
    ): RestTestClient.ResponseSpec =
        client
            .delete()
            .uri(uri)
            .auth(token)
            .exchange()

    protected fun count(
        sql: String,
        vararg args: Any,
    ): Int = jdbcTemplate.queryForObject(sql, Int::class.java, *args) ?: 0

    protected fun userCount(subject: String = JwtTestTokens.SUBJECT): Int =
        jdbcTemplate.queryForObject("select count(*) from users where auth0_subject = ?", Int::class.java, subject)
            ?: 0

    companion object {
        const val POSTGRES_IMAGE: String = "postgres:17.7-alpine"
        const val ALICE: String = "auth0|alice"
        const val BOB: String = "auth0|bob"

        @JvmStatic
        @ServiceConnection
        val postgres: PostgreSQLContainer =
            PostgreSQLContainer(POSTGRES_IMAGE)
                .withDatabaseName("hl_invest")
                .withUsername("hl_invest")
                .withPassword("test")

        @JvmStatic
        val wireMock: WireMockServer =
            WireMockServer(
                WireMockConfiguration
                    .options()
                    .dynamicPort()
                    // The JDK client tries an h2c upgrade that WireMock's Jetty resets.
                    .http2PlainDisabled(true),
            )

        init {
            postgres.start()
            wireMock.start()
        }

        @JvmStatic
        @DynamicPropertySource
        fun registerProperties(registry: DynamicPropertyRegistry) {
            registry.add("invest.auth.jwk-set-uri") { wireMock.baseUrl() + JwtTestTokens.JWKS_PATH }
            registry.add("invest.auth.issuer") { JwtTestTokens.ISSUER }
            registry.add("invest.auth.audience") { JwtTestTokens.AUDIENCE }
            registry.add("invest.auth.claims-namespace") { JwtTestTokens.NAMESPACE }
        }
    }
}
