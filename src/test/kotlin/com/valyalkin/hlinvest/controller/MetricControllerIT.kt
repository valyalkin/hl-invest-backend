package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** 002 US4, `GET /api/v1/metrics`: the Metrics guide from `R__fact_definitions.sql`. */
class MetricControllerIT : AbstractIntegrationTest() {
    private val groups =
        listOf("INCOME_STATEMENT", "BALANCE_SHEET", "CASH_FLOW", "SHARES", "FINANCIALS", "REIT", "MARKET")

    @Test
    fun `every definition on one default page, in group then sort order`() {
        val total = count("SELECT count(*) FROM fact_definitions")
        var items: List<Map<String, Any?>> = emptyList()
        getJson(alice, "/api/v1/metrics")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.page.size")
            .isEqualTo(100)
            .jsonPath("$.page.totalElements")
            .isEqualTo(total)
            .jsonPath("$.items")
            .value<List<Map<String, Any?>>> { items = it }

        assertThat(items).hasSize(total)
        val order = items.map { groups.indexOf(it["statementGroup"]) to (it["sortOrder"] as Int) }
        assertThat(order).isSortedAccordingTo(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
        val revenue = items.first { it["key"] == "revenue" }
        assertThat(revenue["name"]).isNotNull()
        assertThat(revenue["shortMeaning"]).isNotNull()
        assertThat(revenue["unitKind"]).isEqualTo("MONEY")
        assertThat(revenue["optional"]).isEqualTo(false)
        assertThat(revenue["scorecards"] as List<*>).contains("GENERAL")
        assertThat(items.first { it["key"] == "long_term_debt" }["scorecards"] as List<*>).doesNotContain("BANK")
    }

    @Test
    fun `pages and the size cap`() {
        getJson(alice, "/api/v1/metrics?size=10&page=1")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items.length()")
            .isEqualTo(10)
            .jsonPath("$.page.number")
            .isEqualTo(1)
        getJson(alice, "/api/v1/metrics?size=101")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].pointer")
            .isEqualTo("#/size")
    }

    @Test
    fun `without a token it is a 401 problem`() {
        client
            .get()
            .uri("/api/v1/metrics")
            .exchange()
            .expectStatus()
            .isUnauthorized()
    }
}
