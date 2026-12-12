package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.FundamentalsFixtures
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** 002 US2, `GET /api/v1/companies/{companyId}`: the company page header. */
class CompanyDetailIT : AbstractIntegrationTest() {
    private val fixtures by lazy { FundamentalsFixtures(jdbcTemplate) }

    @BeforeEach
    fun seed() {
        fixtures.seed()
    }

    @Test
    fun `the header fields, classification, float and versions`() {
        getJson(alice, "/api/v1/companies/${fixtures.apple}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.name")
            .isEqualTo("Apple Inc.")
            .jsonPath("$.cik")
            .isEqualTo(320193)
            .jsonPath("$.listings")
            .isEqualTo(listOf(mapOf("exchange" to "XNAS", "ticker" to "AAPL")))
            .jsonPath("$.sicCode")
            .isEqualTo(3571)
            .jsonPath("$.sector")
            .isEqualTo("Industry")
            .jsonPath("$.scorecardModel")
            .isEqualTo("GENERAL")
            .jsonPath("$.fiscalYearEnd")
            .isEqualTo("09-27")
            .jsonPath("$.formerNames")
            .isEqualTo(listOf("APPLE COMPUTER INC"))
            .jsonPath("$.country")
            .isEqualTo("US")
            .jsonPath("$.reportingStandard")
            .isEqualTo("US_GAAP")
            .jsonPath("$.publicFloat.amount")
            .isEqualTo("2628553000000.00")
            .jsonPath("$.publicFloatSource")
            .isEqualTo("EDGAR")
            .jsonPath("$.universeRulesVersion")
            .isEqualTo("universe-rules@1.0.0")
            .jsonPath("$.factRulesVersion")
            .isEqualTo("fact-rules@1.0.1")
            .jsonPath("$.factsLoadedAt")
            .isEqualTo("2026-12-08T04:00:00Z")
            .jsonPath("$.firstSeenAt")
            .isEqualTo("2026-12-01T02:00:00Z")
            .jsonPath("$.yearsAvailable")
            .isEqualTo(3)
            .jsonPath("$.secFilingsUrl")
            .isEqualTo("https://www.sec.gov/cgi-bin/browse-edgar?action=getcompany&CIK=0000320193&type=10-K")
    }

    @Test
    fun `listings carry their former tickers`() {
        getJson(alice, "/api/v1/companies/${fixtures.renamed}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.listingDetails.length()")
            .isEqualTo(1)
            .jsonPath("$.listingDetails[0].security.ticker")
            .isEqualTo("META")
            .jsonPath("$.listingDetails[0].primary")
            .isEqualTo(true)
            .jsonPath("$.listingDetails[0].currency")
            .isEqualTo("USD")
            .jsonPath("$.listingDetails[0].formerTickers")
            .isEqualTo(listOf(mapOf("ticker" to "FB", "validFrom" to "2012-05-18", "validTo" to "2022-06-08")))
            .jsonPath("$.sizeBuffer")
            .isEqualTo(true)
            .jsonPath("$.cyclical")
            .isEqualTo(true)
    }

    @Test
    fun `an inactive company keeps its reason and date, and a missing float stays null`() {
        getJson(alice, "/api/v1/companies/${fixtures.delisted}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.status")
            .isEqualTo("INACTIVE")
            .jsonPath("$.inactiveReason")
            .isEqualTo("NOT_LISTED")
            .jsonPath("$.inactiveSince")
            .isEqualTo("2026-12-08")
            .jsonPath("$.listingDetails[0].delistedOn")
            .isEqualTo("2026-11-01")
        getJson(alice, "/api/v1/companies/${fixtures.berkshire}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.publicFloat")
            .doesNotExist()
            .jsonPath("$.sizeUnknown")
            .isEqualTo(true)
            .jsonPath("$.factRulesVersion")
            .doesNotExist()
    }

    @Test
    fun `an unknown or malformed id`() {
        getJson(alice, "/api/v1/companies/6b1f0c52-7d0e-4f4a-9c55-2f2a8a1d3e10")
            .expectStatus()
            .isNotFound()
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("company-not-found")
        getJson(alice, "/api/v1/companies/123")
            .expectStatus()
            .isBadRequest()
    }
}
