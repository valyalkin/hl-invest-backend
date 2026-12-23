package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType

/** 003 T096, `PATCH /api/v1/users/me`: the caller changes only their own base currency. */
class UserSettingsIT : AbstractIntegrationTest() {
    private fun ensure(token: String) {
        client
            .put()
            .uri("/api/v1/users/me")
            .auth(token)
            .exchange()
            .expectStatus()
            .is2xxSuccessful()
    }

    private fun patch(
        token: String,
        json: String,
    ) = sendJson(token, "PATCH", "/api/v1/users/me", json)

    private fun currencyOf(subject: String): String? =
        jdbcTemplate
            .queryForList("SELECT base_currency FROM users WHERE auth0_subject = ?", String::class.java, subject)
            .firstOrNull()
            ?.trim()

    @Test
    fun `CAD is saved and the profile comes back with it`() {
        ensure(alice)

        patch(alice, """{"baseCurrency":"CAD"}""")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.baseCurrency")
            .isEqualTo("CAD")
            .jsonPath("$.id")
            .exists()

        assertThat(currencyOf(ALICE)).isEqualTo("CAD")
        patch(alice, """{"baseCurrency":"USD"}""").expectStatus().isOk()
        assertThat(currencyOf(ALICE)).isEqualTo("USD")
    }

    @Test
    fun `only the caller's own row changes`() {
        ensure(alice)
        ensure(bob)

        patch(bob, """{"baseCurrency":"CAD"}""").expectStatus().isOk()

        assertThat(currencyOf(BOB)).isEqualTo("CAD")
        assertThat(currencyOf(ALICE)).isEqualTo("USD")
    }

    @Test
    fun `an unsupported currency is a 422 naming the field`() {
        ensure(alice)

        patch(alice, """{"baseCurrency":"EUR"}""")
            .expectStatus()
            .isEqualTo(422)
            .expectHeader()
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("unsupported-base-currency")
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/baseCurrency")
            .jsonPath("$.detail")
            .value<String> { assertThat(it).doesNotContain("EUR") }

        assertThat(currencyOf(ALICE)).isEqualTo("USD")
    }

    @Test
    fun `no body is a 400 and a body without the field is a 422 naming it`() {
        ensure(alice)

        client
            .patch()
            .uri("/api/v1/users/me")
            .header("Authorization", "Bearer $alice")
            .contentType(MediaType.APPLICATION_JSON)
            .exchange()
            .expectStatus()
            .isBadRequest()
        patch(alice, "{}")
            .expectStatus()
            .isEqualTo(422)
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/baseCurrency")
    }

    @Test
    fun `before the first PUT there is no record to change`() {
        patch(alice, """{"baseCurrency":"CAD"}""")
            .expectStatus()
            .isNotFound()
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("user-not-found")
        assertThat(currencyOf(ALICE)).isNull()
    }

    @Test
    fun `without a token it is a 401 problem`() {
        client
            .patch()
            .uri("/api/v1/users/me")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"baseCurrency":"CAD"}""")
            .exchange()
            .expectStatus()
            .isUnauthorized()
    }
}
