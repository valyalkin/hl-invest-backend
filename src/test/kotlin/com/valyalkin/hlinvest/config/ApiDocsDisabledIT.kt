package com.valyalkin.hlinvest.config

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource

/**
 * The cluster sets SPRINGDOC_API_DOCS_ENABLED and SPRINGDOC_SWAGGER_UI_ENABLED to false, so the
 * document is not served on the shared host (research R-006). With a valid token the result must
 * be the ordinary 404 problem, not a framework error page.
 */
@TestPropertySource(properties = ["springdoc.api-docs.enabled=false", "springdoc.swagger-ui.enabled=false"])
class ApiDocsDisabledIT : AbstractIntegrationTest() {
    @Test
    fun `with springdoc disabled the document and Swagger UI are a 404 problem`() {
        listOf("/api/v3/api-docs", "/api/v3/api-docs.yaml", "/api/swagger-ui.html").forEach { path ->
            val body =
                client
                    .get()
                    .uri(path)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .exchange()
                    .expectStatus()
                    .isNotFound
                    .expectHeader()
                    .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .expectBody(String::class.java)
                    .returnResult()
                    .responseBody
                    .orEmpty()
            assertThat(body).describedAs(path).contains("\"traceId\"").doesNotContain("openapi")
        }
    }
}
