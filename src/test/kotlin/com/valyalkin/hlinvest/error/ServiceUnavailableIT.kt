package com.valyalkin.hlinvest.error

import com.valyalkin.hlinvest.model.Job
import com.valyalkin.hlinvest.model.UpsertResult
import com.valyalkin.hlinvest.model.VerifiedIdentity
import com.valyalkin.hlinvest.repository.JobRepository
import com.valyalkin.hlinvest.repository.UserRepository
import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.jdbc.CannotGetJdbcConnectionException
import org.springframework.jdbc.core.simple.JdbcClient

/** The database being unreachable is a 503 with a fixed detail, never a 500 or internals. */
@Import(ServiceUnavailableIT.UnreachableDatabase::class)
class ServiceUnavailableIT : AbstractIntegrationTest() {
    @TestConfiguration
    class UnreachableDatabase {
        @Bean
        @Primary
        fun unreachableUsers(jdbc: JdbcClient): UserRepository = UnreachableUserRepository(jdbc)

        @Bean
        @Primary
        fun unreachableJobs(jdbc: JdbcClient): JobRepository = UnreachableJobRepository(jdbc)
    }

    open class UnreachableJobRepository(
        jdbc: JdbcClient,
    ) : JobRepository(jdbc) {
        override fun findPage(
            offset: Long,
            limit: Int,
        ): List<Job> = throw DataAccessResourceFailureException("Connection to postgres-rw:5432 timed out")
    }

    /** Open, because Spring proxies @Repository beans with CGLIB for exception translation. */
    open class UnreachableUserRepository(
        jdbc: JdbcClient,
    ) : UserRepository(jdbc) {
        override fun upsert(identity: VerifiedIdentity): UpsertResult =
            throw CannotGetJdbcConnectionException("Connection to postgres-rw:5432 refused")
    }

    @ParameterizedTest
    @ValueSource(strings = ["PUT /api/v1/users/me", "GET /api/v1/jobs"])
    fun `a dead database is a service-unavailable problem that names nothing internal`(operation: String) {
        val (method, path) = operation.split(' ')
        client
            .method(HttpMethod.valueOf(method))
            .uri(path)
            .header(HttpHeaders.AUTHORIZATION, bearer())
            .exchange()
            .expectStatus()
            .isEqualTo(503)
            .expectBody()
            .jsonPath("$.type")
            .isEqualTo("urn:problem:hl-invest:service-unavailable")
            .jsonPath("$.detail")
            .isEqualTo("The service is temporarily unavailable")
            .jsonPath("$.traceId")
            .exists()
            .consumeWith { result ->
                assertThat(String(result.responseBody ?: ByteArray(0)))
                    .doesNotContain("postgres-rw")
                    .doesNotContain("5432")
                    .doesNotContain("Jdbc")
            }
    }
}
