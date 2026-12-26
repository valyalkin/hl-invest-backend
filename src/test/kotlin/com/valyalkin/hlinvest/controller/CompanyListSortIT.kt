package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.MarketFixtures
import com.valyalkin.hlinvest.support.MarketFixtures.Ev
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** 003 US1, the Companies list's market columns and sorts (FR-020: never sorted by drawdown by default). */
class CompanyListSortIT : AbstractIntegrationTest() {
    private val market by lazy { MarketFixtures(jdbcTemplate) }
    private val day = LocalDate.parse("2026-12-21")

    private fun seed() {
        // name, drawdown, market cap, EV (null = no value), or no market row at all for Charlie
        val rows =
            listOf(
                Triple("Alpha", "-0.500000", "100000000000.00") to Ev.value("90000000000.00", "1.00", "1.00", 2025),
                Triple("Bravo", "-0.100000", "300000000000.00") to Ev.notMeaningful("BANK"),
                Triple("Delta", "-0.300000", "50000000000.00") to Ev.value("500000000000.00", "1.00", "1.00", 2025),
            )
        rows.forEachIndexed { index, (row, ev) ->
            val company = market.company(100 + index, row.first)
            val listing = market.listing(company, row.first.uppercase().take(4))
            market.latest(company, listing, day, "10.000000", row.second, row.third, ev, assumed = index == 1)
        }
        market.listing(market.company(200, "Charlie"), "CHAR")
    }

    private fun names(sort: String? = null): List<String> {
        val body =
            getJson(alice, "/api/v1/companies" + (sort?.let { "?sort=$it" } ?: ""))
                .expectStatus()
                .isOk()
                .expectBody(Map::class.java)
                .returnResult()
                .responseBody
        @Suppress("UNCHECKED_CAST")
        return (body?.get("items") as List<Map<String, Any>>).map { it["name"] as String }
    }

    @Test
    fun `the default order is by name and every item carries market, null without a row`() {
        seed()

        assertThat(names()).containsExactly("Alpha", "Bravo", "Charlie", "Delta")
        getJson(alice, "/api/v1/companies")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[0].market.drawdown")
            .isEqualTo("-0.500000")
            .jsonPath("$.items[0].market.close")
            .isEqualTo(mapOf("amount" to "10.000000", "currency" to "USD"))
            .jsonPath("$.items[0].market.marketCap.amount")
            .isEqualTo("100000000000.00")
            .jsonPath("$.items[0].market.enterpriseValue.status")
            .isEqualTo("VALUE")
            .jsonPath("$.items[0].market.adtv.amount")
            .isEqualTo("25000000.00")
            .jsonPath("$.items[0].market.source")
            .isEqualTo("EODHD")
            .jsonPath("$.items[1].market.enterpriseValue.reason")
            .isEqualTo("BANK")
            .jsonPath("$.items[2].market")
            .isEmpty()
    }

    @Test
    fun `drawdown, market cap and EV sort both ways with missing values last`() {
        seed()

        assertThat(names("drawdown,asc")).containsExactly("Alpha", "Delta", "Bravo", "Charlie")
        assertThat(names("drawdown,desc")).containsExactly("Bravo", "Delta", "Alpha", "Charlie")
        assertThat(names("marketCap,desc")).containsExactly("Bravo", "Alpha", "Delta", "Charlie")
        assertThat(names("marketCap,asc")).containsExactly("Delta", "Alpha", "Bravo", "Charlie")
        assertThat(names("enterpriseValue,desc")).containsExactly("Delta", "Alpha", "Bravo", "Charlie")
        assertThat(names("enterpriseValue,asc")).containsExactly("Alpha", "Delta", "Bravo", "Charlie")
    }

    @Test
    fun `in CAD every list row carries converted close, market cap, EV and traded value`() {
        seed()
        market.fx("USD", day, "1.1836")
        market.fx("CAD", day, "1.6243")
        client
            .put()
            .uri("/api/v1/users/me")
            .auth(alice)
            .exchange()
            .expectStatus()
            .is2xxSuccessful()
        jdbcTemplate.update("UPDATE users SET base_currency = 'CAD' WHERE auth0_subject = ?", ALICE)

        getJson(alice, "/api/v1/companies")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[0].name")
            .isEqualTo("Alpha")
            .jsonPath("$.items[0].market.marketCap.amount")
            .isEqualTo("100000000000.00")
            .jsonPath("$.items[0].market.marketCapConverted.amount")
            .isEqualTo("137233900000.00")
            .jsonPath("$.items[0].market.closeConverted.amount")
            .isEqualTo("13.72")
            .jsonPath("$.items[0].market.adtvConverted.amount")
            .isEqualTo("34308475.00")
            .jsonPath("$.items[0].market.enterpriseValue.converted.rate")
            .isEqualTo("1.372339")
            .jsonPath("$.items[1].market.enterpriseValue.converted")
            .doesNotExist()
            .jsonPath("$.items[2].market")
            .doesNotExist()
    }

    @Test
    fun `a list row says when its market cap includes unlisted classes at the listed price`() {
        seed()

        getJson(alice, "/api/v1/companies?sort=name,asc")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.items[0].market.marketCapAssumed")
            .isEqualTo(false)
            .jsonPath("$.items[1].market.marketCapAssumed")
            .isEqualTo(true)
    }

    @Test
    fun `an unknown sort is a 400 naming the field`() {
        getJson(alice, "/api/v1/companies?sort=close,asc")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].field")
            .isEqualTo("sort")
    }

    @Test
    fun `a page of 50 sorted by drawdown answers in under 300 ms with 1,500 companies`() {
        jdbcTemplate.execute(
            "WITH c AS (INSERT INTO companies (id, cik, name, country, reporting_standard, scorecard_model, " +
                "cyclical, status, first_seen_at, last_evaluated_at, universe_rules_version, size_measure) " +
                "SELECT gen_random_uuid(), 5000000 + n, 'Company ' || lpad(n::text, 4, '0'), 'US', 'US_GAAP', " +
                "'GENERAL', false, 'ACTIVE', now(), now(), 'universe-rules@2.0.0', 'MARKET_CAP' " +
                "FROM generate_series(1, 1500) n RETURNING id, cik), " +
                "l AS (INSERT INTO listings (id, company_id, exchange_mic, ticker, currency, is_primary, sec_order, " +
                "listed_from, security_type, primary_reason) SELECT gen_random_uuid(), id, 'XNYS', 'T' || cik, " +
                "'USD', true, 1, '2007-01-03', 'COMMON_STOCK', 'ONLY_LISTING' FROM c " +
                "RETURNING id, company_id, ticker) " +
                "INSERT INTO company_market_latest (company_id, trade_date, primary_listing_id, close, currency, " +
                "drawdown, high_52w, high_52w_date, high_window_kind, market_cap, market_cap_partial, ev_status, " +
                "ev_reason, updated_at) SELECT company_id, '2026-12-21', id, 10, 'USD', -random() * 0.9, 20, " +
                "'2026-06-01', 'FULL', 5000000000, false, 'UNAVAILABLE', 'NO_CASH', now() FROM l",
        )
        names("drawdown,asc") // warm up

        val started = System.nanoTime()
        val page = names("drawdown,asc")
        val elapsedMs = (System.nanoTime() - started) / 1_000_000

        assertThat(page).hasSize(50)
        assertThat(elapsedMs).isLessThan(300)
    }
}
