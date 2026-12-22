package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.dao.DataIntegrityViolationException
import java.util.UUID

/**
 * Pins the 002 schema (V3-V5 and R__fact_definitions, data-model.md of
 * 002-us-universe-fundamentals) to the database itself.
 */
class FundamentalsSchemaIT : AbstractIntegrationTest() {
    // ----------------------------------------------------------------------------------- tables

    @Test
    fun `the 002 tables exist with their columns`() {
        TABLE_COLUMNS.forEach { (table, columns) ->
            assertThat(columnsOf(table)).describedAs(table).containsExactlyInAnyOrderElementsOf(columns)
        }
    }

    @Test
    fun `fact values are exact numerics and the source columns are required`() {
        val value = column("financial_facts", "value")
        assertThat(value["data_type"]).isEqualTo("numeric")
        assertThat(value["numeric_precision"]).isEqualTo(28)
        assertThat(value["numeric_scale"]).isEqualTo(6)
        assertThat(column("filings", "source")["is_nullable"]).isEqualTo("NO")
        assertThat(column("financial_facts", "source")["is_nullable"]).isEqualTo("NO")
        assertThat(column("companies", "public_float")["numeric_precision"]).isEqualTo(20)
    }

    @Test
    fun `the indexes from the data model exist`() {
        assertThat(indexesOf("companies")).contains(
            "uq_companies_cik",
            "ix_companies_status_name",
            "ix_companies_status_float",
            "ix_companies_lower_name",
        )
        assertThat(indexesOf("listings")).contains(
            "uq_listings_one_primary",
            "uq_listings_company_ticker",
            "ix_listings_lower_ticker",
        )
        assertThat(indexesOf("listing_ticker_history")).contains("ix_listing_ticker_history_lower_ticker")
        assertThat(indexesOf("filings")).contains("ix_filings_company_filed")
        assertThat(indexesOf("financial_facts")).contains("uq_financial_facts_row", "ix_financial_facts_as_of")
        assertThat(indexesOf("company_coverage"))
            .contains("ix_company_coverage_min_core_years", "ix_company_coverage_stale_after")
    }

    // ------------------------------------------------------------------------- reference data

    @Test
    fun `the two data jobs are registered`() {
        val rows =
            jdbcTemplate.queryForList(
                "SELECT name, display_name, stale_after::text AS stale_after, max_duration::text AS max_duration " +
                    "FROM jobs WHERE name IN ('fundamentals-refresh', 'universe-refresh') ORDER BY name",
            )

        assertThat(rows.map { it["name"] }).containsExactly("fundamentals-refresh", "universe-refresh")
        assertThat(rows.map { it["display_name"] }).containsExactly("Fundamentals refresh", "Universe refresh")
        assertThat(rows).allSatisfy({ assertThat(it["stale_after"]).isEqualTo("14 days") })
        // V8 (003) raised fundamentals-refresh to 2 hours for the first per-class share count load.
        assertThat(rows.map { it["max_duration"] }).containsExactly("02:00:00", "01:00:00")
        assertThat(column("job_runs", "rule_set_version")["is_nullable"]).isEqualTo("YES")
        assertThat(column("job_runs", "rule_set_version")["character_maximum_length"]).isEqualTo(48)
    }

    @Test
    fun `fact_definitions holds exactly the docs-metrics keys`() {
        val keys = jdbcTemplate.queryForList("SELECT key FROM fact_definitions", String::class.java)

        assertThat(keys).containsExactlyInAnyOrderElementsOf(METRICS_KEYS)
    }

    @Test
    fun `fact_definitions rows are complete and scorecards follow the rule file`() {
        val rows = jdbcTemplate.queryForList("SELECT * FROM fact_definitions")
        assertThat(rows).allSatisfy({
            assertThat(it["name"] as String).isNotBlank()
            assertThat((it["short_meaning"] as String).length).isBetween(1, 200)
            assertThat(it["short_meaning"] as String).doesNotContain("\n")
            assertThat(it["explanation"] as String).isNotBlank()
            assertThat(it["feeds"] as String).isNotBlank()
        })

        assertThat(scorecardsOf("net_interest_income")).containsExactly("BANK")
        assertThat(scorecardsOf("real_estate_depreciation")).containsExactly("REIT")
        assertThat(scorecardsOf("gross_profit")).containsExactly("GENERAL")
        assertThat(scorecardsOf("ppe_net")).containsExactly("GENERAL")
        assertThat(scorecardsOf("capex")).containsExactlyInAnyOrder("GENERAL", "REIT")
        assertThat(scorecardsOf("retained_earnings")).containsExactlyInAnyOrder("GENERAL", "BANK", "INSURANCE")
        assertThat(scorecardsOf("total_debt")).containsExactlyInAnyOrder("GENERAL", "INSURANCE", "REIT")
        assertThat(scorecardsOf("operating_lease_liabilities"))
            .containsExactlyInAnyOrder("GENERAL", "INSURANCE", "REIT")
        assertThat(scorecardsOf("revenue")).containsExactlyInAnyOrder("GENERAL", "BANK", "INSURANCE", "REIT")

        val optional =
            jdbcTemplate.queryForList("SELECT key FROM fact_definitions WHERE is_optional", String::class.java)
        assertThat(optional).containsExactlyInAnyOrder(
            "stock_based_compensation",
            "short_term_borrowings",
            "goodwill",
            "intangibles",
            "goodwill_impairment",
            "operating_lease_liabilities",
            "preferred_dividends",
            "preferred_equity",
        )
        assertThat(unitKindOf("diluted_shares")).isEqualTo("SHARES")
        assertThat(unitKindOf("revenue")).isEqualTo("MONEY")
    }

    // ------------------------------------------------------------------------------ valid rows

    @Test
    fun `a complete valid company, listing, filing, fact and gap are accepted`() {
        val company = insertCompany()
        val listing = insertListing(company)
        jdbcTemplate.update(
            "INSERT INTO listing_ticker_history (listing_id, ticker, valid_from, valid_to) " +
                "VALUES (?, 'FB', '2012-05-18', '2022-06-08')",
            listing,
        )
        insertFiling(company, "0000320193-24-000123")
        insertFact(company, "0000320193-24-000123", periodStart = "2023-10-01")
        jdbcTemplate.update(
            "INSERT INTO fact_gaps (company_id, fact_key, fiscal_year, reason, rules_version) " +
                "VALUES (?, 'sga', 2024, 'NOT_REPORTED', 'fact-rules@1.0.0')",
            company,
        )
        jdbcTemplate.update(
            "INSERT INTO company_coverage (company_id, core_years, min_core_years, gaps_not_reported, " +
                "gaps_no_mapped_line, gaps_failed_check, rules_version, computed_at) " +
                "VALUES (?, '{\"revenue\": 17}'::jsonb, 17, 1, 0, 0, 'fact-rules@1.0.0', now())",
            company,
        )

        assertThat(count("SELECT count(*) FROM financial_facts")).isEqualTo(1)
        assertThat(count("SELECT count(*) FROM company_coverage")).isEqualTo(1)
    }

    @Test
    fun `the shared 002 test dataset satisfies every constraint`() {
        com.valyalkin.hlinvest.support
            .FundamentalsFixtures(jdbcTemplate)
            .seed()

        assertThat(count("SELECT count(*) FROM companies")).isEqualTo(5)
        assertThat(count("SELECT count(*) FROM financial_facts WHERE change_kind = 'RESTATEMENT'")).isEqualTo(1)
        assertThat(count("SELECT count(*) FROM financial_facts WHERE period_kind = 'TRANSITION'")).isEqualTo(1)
        assertThat(count("SELECT count(DISTINCT reason) FROM fact_gaps")).isEqualTo(3)
        assertThat(count("SELECT count(*) FROM company_coverage")).isEqualTo(4)
    }

    // ---------------------------------------------------------------------------- bad rows

    @ParameterizedTest
    @ValueSource(
        strings = [
            "scorecard OTHER",
            "status DELETED",
            "inactive without reason",
            "active with reason",
            "inactive without since",
            "float without as-of",
            "float without source",
            "float source EODHD",
            "negative retain count",
            "cik zero",
            "duplicate cik",
            "standard IFRS9",
        ],
    )
    fun `a bad company is refused`(case: String) {
        assertThatThrownBy { insertBadCompany(case) }
            .describedAs(case)
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "exchange XLON",
            "second primary",
            "same ticker twice",
            "history ends before it starts",
        ],
    )
    fun `a bad listing is refused`(case: String) {
        val company = insertCompany()
        insertListing(company)
        assertThatThrownBy { insertBadListing(case, company) }
            .describedAs(case)
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    fun `a delisted primary does not block a new primary`() {
        val company = insertCompany()
        val old = insertListing(company)
        jdbcTemplate.update("UPDATE listings SET delisted_on = '2025-01-01' WHERE id = ?", old)

        assertThat(insertListing(company, ticker = "NEWT")).isNotNull()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "filing source EODHD",
            "filing source null",
            "filing form 10-Q",
            "fact source EODHD",
            "fact source null",
            "period QUARTER",
            "change kind REVISED",
            "unknown fact key",
            "unknown filing",
            "end before start",
            "duplicate with start",
            "duplicate instant",
            "gap reason ZERO",
            "failed check without name",
            "check name without failed check",
            "negative gap count",
            "fact definition Bad-Key",
        ],
    )
    fun `a bad fact row is refused`(case: String) {
        val company = insertCompany()
        insertFiling(company, ACCESSION)
        assertThatThrownBy { insertBadFact(case, company) }
            .describedAs(case)
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    // ----------------------------------------------------------------------------- helpers

    private fun insertBadCompany(case: String) {
        when (case) {
            "scorecard OTHER" -> {
                insertCompany(scorecard = "OTHER")
            }

            "status DELETED" -> {
                insertCompany(status = "DELETED")
            }

            "inactive without reason" -> {
                insertCompany(status = "INACTIVE", inactiveSince = "2026-12-01")
            }

            "active with reason" -> {
                insertCompany(inactiveReason = "NOT_LISTED")
            }

            "inactive without since" -> {
                insertCompany(status = "INACTIVE", inactiveReason = "NOT_LISTED")
            }

            "float without as-of" -> {
                insertCompany(floatAsOf = null)
            }

            "float without source" -> {
                insertCompany(floatSource = null)
            }

            "float source EODHD" -> {
                insertCompany(floatSource = "EODHD")
            }

            "negative retain count" -> {
                insertCompany(belowRetainCount = -1)
            }

            "cik zero" -> {
                insertCompany(cik = 0)
            }

            "duplicate cik" -> {
                insertCompany(cik = 42)
                insertCompany(cik = 42)
            }

            else -> {
                insertCompany(standard = "IFRS9")
            }
        }
    }

    private fun insertBadListing(
        case: String,
        company: UUID,
    ) {
        when (case) {
            "exchange XLON" -> {
                insertListing(company, ticker = "OTHR", exchange = "XLON", primary = false)
            }

            "second primary" -> {
                insertListing(company, ticker = "OTHR")
            }

            "same ticker twice" -> {
                insertListing(company, primary = false)
            }

            else -> {
                jdbcTemplate.update(
                    "INSERT INTO listing_ticker_history (listing_id, ticker, valid_from, valid_to) " +
                        "SELECT id, 'OLD', '2020-01-02', '2020-01-01' FROM listings WHERE company_id = ?",
                    company,
                )
            }
        }
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun insertBadFact(
        case: String,
        company: UUID,
    ) {
        when (case) {
            "filing source EODHD" -> {
                insertFiling(company, "0000000001-24-000001", source = "EODHD")
            }

            "filing source null" -> {
                insertFiling(company, "0000000001-24-000001", source = null)
            }

            "filing form 10-Q" -> {
                insertFiling(company, "0000000001-24-000001", form = "10-Q")
            }

            "fact source EODHD" -> {
                insertFact(company, ACCESSION, source = "EODHD")
            }

            "fact source null" -> {
                insertFact(company, ACCESSION, source = null)
            }

            "period QUARTER" -> {
                insertFact(company, ACCESSION, periodKind = "QUARTER")
            }

            "change kind REVISED" -> {
                insertFact(company, ACCESSION, changeKind = "REVISED")
            }

            "unknown fact key" -> {
                insertFact(company, ACCESSION, factKey = "ebitda")
            }

            "unknown filing" -> {
                insertFact(company, "0000000009-24-000009")
            }

            "end before start" -> {
                insertFact(company, ACCESSION, periodStart = "2025-01-01")
            }

            "duplicate with start" -> {
                insertFact(company, ACCESSION, periodStart = "2023-10-01")
                insertFact(company, ACCESSION, periodStart = "2023-10-01", value = "2")
            }

            "duplicate instant" -> {
                insertFact(company, ACCESSION, factKey = "cash", periodStart = null)
                insertFact(company, ACCESSION, factKey = "cash", periodStart = null, value = "2")
            }

            "gap reason ZERO" -> {
                insertGap(company, reason = "ZERO", checkName = null)
            }

            "failed check without name" -> {
                insertGap(company, reason = "FAILED_CHECK", checkName = null)
            }

            "check name without failed check" -> {
                insertGap(company, reason = "NOT_REPORTED", checkName = "MAGNITUDE")
            }

            "negative gap count" -> {
                jdbcTemplate.update(
                    "INSERT INTO company_coverage (company_id, core_years, min_core_years, gaps_not_reported, " +
                        "gaps_no_mapped_line, gaps_failed_check, rules_version, computed_at) " +
                        "VALUES (?, '{}'::jsonb, 0, -1, 0, 0, 'fact-rules@1.0.0', now())",
                    company,
                )
            }

            else -> {
                jdbcTemplate.update(
                    "INSERT INTO fact_definitions (key, name, statement_group, sort_order, short_meaning, " +
                        "explanation, feeds, scorecards, unit_kind, is_optional) VALUES ('Bad-Key', 'x', " +
                        "'INCOME_STATEMENT', 1, 'x', 'x', 'x', '{GENERAL}', 'MONEY', false)",
                )
            }
        }
    }

    @Suppress("LongParameterList")
    private fun insertCompany(
        cik: Int = nextCik++,
        scorecard: String = "GENERAL",
        status: String = "ACTIVE",
        inactiveReason: String? = null,
        inactiveSince: String? = null,
        floatAsOf: String? = "2024-03-29",
        floatSource: String? = "EDGAR",
        belowRetainCount: Int = 0,
        standard: String = "US_GAAP",
    ): UUID {
        val id = UUID.randomUUID()
        jdbcTemplate.update(
            "INSERT INTO companies (id, cik, name, country, reporting_standard, scorecard_model, cyclical, " +
                "public_float, public_float_as_of, public_float_source, status, inactive_reason, inactive_since, " +
                "below_retain_count, first_seen_at, last_evaluated_at, universe_rules_version) " +
                "VALUES (?, ?, 'Example Inc.', 'US', ?, ?, false, 2500000000, ?::date, ?, ?, ?, ?::date, ?, " +
                "now(), now(), 'universe-rules@1.0.0')",
            id,
            cik,
            standard,
            scorecard,
            floatAsOf,
            floatSource,
            status,
            inactiveReason,
            inactiveSince,
            belowRetainCount,
        )
        return id
    }

    private fun insertListing(
        company: UUID,
        ticker: String = "EXMP",
        exchange: String = "XNAS",
        primary: Boolean = true,
    ): UUID {
        val id = UUID.randomUUID()
        jdbcTemplate.update(
            "INSERT INTO listings (id, company_id, exchange_mic, ticker, currency, is_primary, sec_order, " +
                "listed_from) VALUES (?, ?, ?, ?, 'USD', ?, 1, '2026-12-01')",
            id,
            company,
            exchange,
            ticker,
            primary,
        )
        return id
    }

    private fun insertFiling(
        company: UUID,
        accession: String,
        form: String = "10-K",
        source: String? = "EDGAR",
    ) {
        jdbcTemplate.update(
            "INSERT INTO filings (accession_number, company_id, form, filed_on, period_end, source) " +
                "VALUES (?, ?, ?, '2024-11-01', '2024-09-28', ?)",
            accession,
            company,
            form,
            source,
        )
    }

    @Suppress("LongParameterList")
    private fun insertFact(
        company: UUID,
        accession: String,
        factKey: String = "revenue",
        periodStart: String? = "2023-10-01",
        value: String = "391035000000",
        periodKind: String = "ANNUAL",
        changeKind: String = "ORIGINAL",
        source: String? = "EDGAR",
    ) {
        jdbcTemplate.update(
            "INSERT INTO financial_facts (id, company_id, fact_key, period_kind, fiscal_year, period_start, " +
                "period_end, value, unit, currency, concept, is_fallback, accession_number, filed_on, source, " +
                "retrieved_at, rules_version, change_kind) VALUES (?, ?, ?, ?, 2024, ?::date, '2024-09-28', " +
                "?::numeric, 'USD', 'USD', 'us-gaap:Revenues', false, ?, '2024-11-01', ?, now(), " +
                "'fact-rules@1.0.0', ?)",
            UUID.randomUUID(),
            company,
            factKey,
            periodKind,
            periodStart,
            value,
            accession,
            source,
            changeKind,
        )
    }

    private fun insertGap(
        company: UUID,
        reason: String,
        checkName: String?,
    ) {
        jdbcTemplate.update(
            "INSERT INTO fact_gaps (company_id, fact_key, fiscal_year, reason, check_name, rules_version) " +
                "VALUES (?, 'revenue', 2024, ?, ?, 'fact-rules@1.0.0')",
            company,
            reason,
            checkName,
        )
    }

    private fun columnsOf(table: String): List<String> =
        jdbcTemplate
            .queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_name = ?",
                String::class.java,
                table,
            ).filterNotNull()

    private fun column(
        table: String,
        name: String,
    ): Map<String, Any?> =
        jdbcTemplate.queryForMap(
            "SELECT data_type, is_nullable, character_maximum_length, numeric_precision, numeric_scale " +
                "FROM information_schema.columns WHERE table_name = ? AND column_name = ?",
            table,
            name,
        )

    private fun indexesOf(table: String): List<String> =
        jdbcTemplate
            .queryForList("SELECT indexname FROM pg_indexes WHERE tablename = ?", String::class.java, table)
            .filterNotNull()

    private fun scorecardsOf(key: String): List<String> =
        jdbcTemplate
            .queryForList(
                "SELECT unnest(scorecards) FROM fact_definitions WHERE key = ?",
                String::class.java,
                key,
            ).filterNotNull()

    private fun unitKindOf(key: String): String? =
        jdbcTemplate.queryForObject("SELECT unit_kind FROM fact_definitions WHERE key = ?", String::class.java, key)

    private var nextCik = 1000

    private companion object {
        const val ACCESSION = "0000320193-24-000123"

        /** Columns per table, as in data-model.md. */
        val TABLE_COLUMNS: Map<String, List<String>> =
            mapOf(
                "companies" to
                    words(
                        "id cik name former_names country reporting_standard sic_code sic_description " +
                            "scorecard_model cyclical fiscal_year_end public_float public_float_as_of " +
                            "public_float_source status inactive_reason inactive_since size_unknown " +
                            "below_retain_count first_seen_at last_evaluated_at universe_rules_version " +
                            "latest_annual_accession facts_loaded_accession facts_loaded_rules_version " +
                            "facts_loaded_at " +
                            // Added by V7 (003).
                            "size_measure size_below_since liquidity_below_since share_class_basis " +
                            "class_facts_loaded_at",
                    ),
                "listings" to
                    words(
                        "id company_id exchange_mic ticker currency is_primary sec_order listed_from delisted_on " +
                            // Added by V7 (003).
                            "security_type share_class_member share_class_label provider_symbol history_loaded_at " +
                            "primary_reason",
                    ),
                "listing_ticker_history" to words("listing_id ticker valid_from valid_to"),
                "fact_definitions" to
                    words(
                        "key name statement_group sort_order short_meaning explanation feeds scorecards " +
                            "unit_kind is_optional",
                    ),
                "filings" to words("accession_number company_id form filed_on period_end source"),
                "financial_facts" to
                    words(
                        "id company_id fact_key period_kind fiscal_year period_start period_end value unit " +
                            "currency concept is_fallback derived_from accession_number filed_on source " +
                            "retrieved_at rules_version change_kind " +
                            // Added by V7 (003).
                            "share_class_basis",
                    ),
                "fact_gaps" to
                    words(
                        "company_id fact_key fiscal_year reason check_name raw_value raw_unit accession_number " +
                            "rules_version",
                    ),
                "company_coverage" to
                    words(
                        "company_id core_years min_core_years gaps_not_reported gaps_no_mapped_line " +
                            "gaps_failed_check first_fiscal_year last_fiscal_year last_fiscal_year_end " +
                            "last_annual_filed_on fundamentals_stale_after rules_version computed_at",
                    ),
            )

        private fun words(text: String): List<String> = text.split(" ")

        /** Every key in docs/metrics.md of the spec repository (002, plus 003's market measures). */
        val METRICS_KEYS =
            listOf(
                // income statement
                "revenue",
                "cost_of_revenue",
                "gross_profit",
                "sga",
                "depreciation_amortization",
                "operating_income",
                "interest_expense",
                "pretax_income",
                "income_tax",
                "net_income",
                "preferred_dividends",
                "goodwill_impairment",
                // balance sheet
                "total_assets",
                "current_assets",
                "current_liabilities",
                "cash",
                "receivables",
                "ppe_net",
                "goodwill",
                "intangibles",
                "total_liabilities",
                "long_term_debt",
                "current_debt",
                "short_term_borrowings",
                "total_debt",
                "operating_lease_liabilities",
                "equity",
                "preferred_equity",
                "retained_earnings",
                // cash flow
                "operating_cash_flow",
                "capex",
                "share_repurchases",
                "dividends_paid",
                "stock_based_compensation",
                // shares and cover page
                "diluted_shares",
                "shares_outstanding",
                "public_float",
                // bank and REIT extras
                "net_interest_income",
                "credit_loss_provision",
                "noninterest_expense",
                "real_estate_depreciation",
                "gain_on_property_sales",
                // market measures (003)
                "latest_close",
                "high_52w",
                "drawdown",
                "market_cap",
                "enterprise_value",
                "adtv",
                "split_adjustment",
            )
    }
}
