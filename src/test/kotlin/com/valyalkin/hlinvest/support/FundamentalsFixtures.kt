package com.valyalkin.hlinvest.support

import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.util.UUID

/**
 * A small 002 dataset inserted the way the worker would write it (data-model.md of
 * 002-us-universe-fundamentals), for every backend test that reads companies, facts, gaps or
 * coverage. Call [seed] once per test; [AbstractIntegrationTest] truncates between tests.
 *
 * | Company          | Scorecard | Shape                                                           |
 * |------------------|-----------|-----------------------------------------------------------------|
 * | [apple]          | GENERAL   | FY2022-2024 facts; FY2023 revenue restated by a 10-K/A;         |
 * |                  |           | FY2022 shares split-adjusted in the FY2024 10-K; derived debt   |
 * | [jpmorgan]       | BANK      | Revenue only; gaps NO_MAPPED_LINE and NOT_REPORTED; stale       |
 * | [berkshire]      | INSURANCE | No float (size unknown); operating income by fallback           |
 * | [delisted]       | GENERAL   | INACTIVE (NOT_LISTED); one fact                                 |
 * | [renamed]        | GENERAL   | Ticker META, formerly FB; FY2021 and FY2023, FY2022 missing;    |
 * |                  |           | a FAILED_CHECK gap; a TRANSITION period; float below US$2B kept |
 */
class FundamentalsFixtures(
    private val jdbc: JdbcTemplate,
) {
    val apple: UUID = UUID.fromString("a0000000-0000-4000-8000-000000000001")
    val jpmorgan: UUID = UUID.fromString("a0000000-0000-4000-8000-000000000002")
    val berkshire: UUID = UUID.fromString("a0000000-0000-4000-8000-000000000003")
    val delisted: UUID = UUID.fromString("a0000000-0000-4000-8000-000000000004")
    val renamed: UUID = UUID.fromString("a0000000-0000-4000-8000-000000000005")

    val nvidia: UUID = UUID.fromString("a0000000-0000-4000-8000-000000000006")

    /**
     * 003 US3 (opt-in): NVIDIA-like 10:1 split on 2024-06-10 with share facts filed either side, and
     * Berkshire on a class A basis (BRK-B's 50:1 split of 2010-01-21 must not touch it).
     */
    fun seedShareBasis() {
        company(nvidia, 1045810, "NVIDIA Corporation", "GENERAL", sic = 3674, fye = "0126", float = "2000000000000")
        val nvda = listing(nvidia, "NVDA", "XNAS")
        split(nvda, "2024-06-10", 10, 1)
        val years =
            listOf(
                Triple(2023, "2022-01-31" to "2023-01-29", NVDA_FY2023 to "2023-02-24"),
                Triple(2024, "2023-01-30" to "2024-01-28", NVDA_FY2024 to "2024-02-21"),
                Triple(2025, "2024-01-29" to "2025-01-26", NVDA_FY2025 to "2025-02-26"),
            )
        val diluted = mapOf(2023 to "2507000000", 2024 to "2494000000", 2025 to "24804000000")
        for ((year, period, filed) in years) {
            filing(nvidia, filed.first, "10-K", filed.second, period.second)
            fact(nvidia, "revenue", year, period.first, period.second, "60922000000", filed.first)
            fact(
                nvidia,
                "diluted_shares",
                year,
                period.first,
                period.second,
                diluted.getValue(year),
                filed.first,
                unit = "shares",
                currency = null,
                concept = "us-gaap:WeightedAverageNumberOfDilutedSharesOutstanding",
            )
        }
        seedBerkshireClassA()
    }

    private fun seedBerkshireClassA() {
        jdbc.update("UPDATE companies SET share_class_basis = 'us-gaap:CommonClassAMember' WHERE id = ?", berkshire)
        val brkB = jdbc.queryForObject("SELECT id FROM listings WHERE ticker = 'BRK-B'", UUID::class.java)!!
        split(brkB, "2010-01-21", 50, 1)
        jdbc.update(
            "INSERT INTO listings (id, company_id, exchange_mic, ticker, currency, is_primary, sec_order, " +
                "listed_from) VALUES (?, ?, 'XNYS', 'BRK-A', 'USD', false, 2, '2026-12-01')",
            UUID.randomUUID(),
            berkshire,
        )
        filing(berkshire, BRK_FY2009, "10-K", "2010-02-26", "2009-12-31")
        fact(
            berkshire,
            "diluted_shares",
            2009,
            "2009-01-01",
            "2009-12-31",
            "1552558",
            BRK_FY2009,
            unit = "shares",
            currency = null,
            concept = "us-gaap:WeightedAverageNumberOfSharesOutstandingBasic",
            derivedFrom = listOf("us-gaap:WeightedAverageNumberOfSharesOutstandingBasic[us-gaap:CommonClassAMember]"),
        )
        jdbc.update(
            "UPDATE financial_facts SET share_class_basis = 'Class A equivalents' WHERE accession_number = ?",
            BRK_FY2009,
        )
        jdbc.update(
            "INSERT INTO class_share_counts (id, company_id, accession_number, filed_on, class_member, " +
                "trading_symbol, shares, as_of, source, retrieved_at) VALUES (?, ?, ?, '2025-02-24', " +
                "'us-gaap:CommonClassAMember', 'BRK-A', 511820, '2025-02-10', 'EDGAR', now())",
            UUID.randomUUID(),
            berkshire,
            BRK_FY2024,
        )
    }

    private fun split(
        listing: UUID,
        effective: String,
        numerator: Int,
        denominator: Int,
    ) {
        jdbc.update(
            "INSERT INTO corporate_actions (id, listing_id, kind, effective_date, ratio_numerator, " +
                "ratio_denominator, source, retrieved_at) VALUES (?, ?, 'SPLIT', ?::date, ?, ?, 'EODHD', now())",
            UUID.randomUUID(),
            listing,
            effective,
            numerator,
            denominator,
        )
    }

    fun seed() {
        seedCompanies()
        seedApple()
        seedJpMorgan()
        seedBerkshire()
        seedDelisted()
        seedRenamed()
    }

    // ------------------------------------------------------------------------------ companies

    private fun seedCompanies() {
        company(apple, 320193, "Apple Inc.", "GENERAL", sic = 3571, fye = "0927", float = "2628553000000")
        listing(apple, "AAPL", "XNAS")
        company(jpmorgan, 19617, "JPMorgan Chase & Co.", "BANK", sic = 6021, fye = "1231", float = "487000000000")
        listing(jpmorgan, "JPM", "XNYS")
        company(berkshire, 1067983, "Berkshire Hathaway Inc.", "INSURANCE", sic = 6331, fye = "1231", float = null)
        listing(berkshire, "BRK-B", "XNYS")
        company(
            delisted,
            1001,
            "Gone Corp.",
            "GENERAL",
            sic = 2834,
            fye = "1231",
            float = "3000000000",
            status = "INACTIVE",
            inactiveReason = "NOT_LISTED",
        )
        listing(delisted, "GONE", "XNYS", delistedOn = LocalDate.parse("2026-11-01"))
        company(
            renamed,
            1326801,
            "Meta Platforms, Inc.",
            "GENERAL",
            sic = 7370,
            fye = "1231",
            float = "1500000000",
            cyclical = true,
            belowRetainCount = 0,
        )
        val metaListing = listing(renamed, "META", "XNAS")
        jdbc.update(
            "INSERT INTO listing_ticker_history (listing_id, ticker, valid_from, valid_to) " +
                "VALUES (?, 'FB', '2012-05-18', '2022-06-08')",
            metaListing,
        )
    }

    // ---------------------------------------------------------------------------------- facts

    private fun seedApple() {
        filing(apple, AAPL_FY2022, "10-K", "2022-10-28", "2022-09-24")
        filing(apple, AAPL_FY2023, "10-K", "2023-11-03", "2023-09-30")
        filing(apple, AAPL_FY2024, "10-K", "2024-11-01", "2024-09-28")
        filing(apple, AAPL_FY2023_AMENDED, "10-K/A", "2024-02-01", "2023-09-30")
        val years =
            listOf(
                Triple(2022, "2021-09-26" to "2022-09-24", AAPL_FY2022),
                Triple(2023, "2022-09-25" to "2023-09-30", AAPL_FY2023),
                Triple(2024, "2023-10-01" to "2024-09-28", AAPL_FY2024),
            )
        val revenue = mapOf(2022 to "394328000000", 2023 to "383285000000", 2024 to "391035000000")
        val netIncome = mapOf(2022 to "99803000000", 2023 to "96995000000", 2024 to "93736000000")
        for ((year, period, accession) in years) {
            fact(apple, "revenue", year, period.first, period.second, revenue.getValue(year), accession)
            fact(apple, "net_income", year, period.first, period.second, netIncome.getValue(year), accession)
            fact(apple, "cash", year, null, period.second, "29965000000", accession)
            fact(
                apple,
                "diluted_shares",
                year,
                period.first,
                period.second,
                "15408095000",
                accession,
                unit = "shares",
                currency = null,
                concept = "us-gaap:WeightedAverageNumberOfDilutedSharesOutstanding",
            )
        }
        // FY2023 revenue restated by the amendment filed on 2024-02-01.
        fact(
            apple,
            "revenue",
            2023,
            "2022-09-25",
            "2023-09-30",
            "383933000000",
            AAPL_FY2023_AMENDED,
            changeKind = "RESTATEMENT",
        )
        seedAppleAdjustments()
        coverage(apple, minCoreYears = 3, lastFiscalYearEnd = "2024-09-28", lastFiled = "2024-11-01")
    }

    /** A split-adjusted share count, a derived value and the load stamp. */
    private fun seedAppleAdjustments() {
        // FY2022 diluted shares restated for a 4-for-1 split in the FY2024 10-K (illustrative).
        fact(
            apple,
            "diluted_shares",
            2022,
            "2021-09-26",
            "2022-09-24",
            "61632380000",
            AAPL_FY2024,
            unit = "shares",
            currency = null,
            concept = "us-gaap:WeightedAverageNumberOfDilutedSharesOutstanding",
            changeKind = "SPLIT",
        )
        fact(
            apple,
            "long_term_debt",
            2024,
            null,
            "2024-09-28",
            "85750000000",
            AAPL_FY2024,
            concept = "derived:long_term_debt",
            derivedFrom = listOf("us-gaap:LongTermDebt", "us-gaap:LongTermDebtCurrent"),
        )
        jdbc.update(
            "UPDATE companies SET facts_loaded_accession = ?, facts_loaded_rules_version = 'fact-rules@1.0.1', " +
                "facts_loaded_at = '2026-12-08T04:00:00Z', former_names = ARRAY['APPLE COMPUTER INC'] WHERE id = ?",
            AAPL_FY2024,
            apple,
        )
    }

    private fun seedJpMorgan() {
        filing(jpmorgan, JPM_FY2024, "10-K", "2025-02-14", "2024-12-31")
        fact(jpmorgan, "revenue", 2024, "2024-01-01", "2024-12-31", "177556000000", JPM_FY2024)
        gap(jpmorgan, "operating_income", 2024, "NO_MAPPED_LINE")
        gap(jpmorgan, "net_interest_income", 2024, "NOT_REPORTED")
        coverage(
            jpmorgan,
            minCoreYears = 1,
            lastFiscalYearEnd = "2024-12-31",
            lastFiled = "2025-02-14",
            notReported = 1,
            noMappedLine = 1,
            staleAfter = "2026-03-31",
        )
    }

    private fun seedBerkshire() {
        filing(berkshire, BRK_FY2024, "10-K", "2025-02-24", "2024-12-31")
        fact(
            berkshire,
            "operating_income",
            2024,
            "2024-01-01",
            "2024-12-31",
            "112640000000",
            BRK_FY2024,
            concept = "us-gaap:IncomeLossFromContinuingOperationsBeforeIncomeTaxes",
            fallback = true,
        )
        coverage(berkshire, minCoreYears = 1, lastFiscalYearEnd = "2024-12-31", lastFiled = "2025-02-24")
        jdbc.update("UPDATE companies SET size_unknown = true WHERE id = ?", berkshire)
    }

    private fun seedDelisted() {
        filing(delisted, GONE_FY2024, "10-K", "2025-03-01", "2024-12-31")
        fact(delisted, "revenue", 2024, "2024-01-01", "2024-12-31", "5000000000", GONE_FY2024)
    }

    private fun seedRenamed() {
        filing(renamed, META_FY2021, "10-K", "2022-02-03", "2021-12-31")
        filing(renamed, META_FY2023, "10-K", "2024-02-02", "2023-12-31")
        filing(renamed, META_TRANSITION, "10-KT", "2024-05-01", "2024-03-31")
        fact(renamed, "revenue", 2021, "2021-01-01", "2021-12-31", "117929000000", META_FY2021)
        fact(renamed, "revenue", 2023, "2023-01-01", "2023-12-31", "134902000000", META_FY2023)
        fact(
            renamed,
            "revenue",
            2023,
            "2024-01-01",
            "2024-03-31",
            "36455000000",
            META_TRANSITION,
            periodKind = "TRANSITION",
        )
        gap(renamed, "cash", 2023, "FAILED_CHECK", checkName = "MAGNITUDE", raw = "-5", accession = META_FY2023)
        coverage(
            renamed,
            minCoreYears = 2,
            lastFiscalYearEnd = "2023-12-31",
            lastFiled = "2024-05-01",
            failedCheck = 1,
        )
    }

    // -------------------------------------------------------------------------------- writers

    @Suppress("LongParameterList")
    private fun company(
        id: UUID,
        cik: Int,
        name: String,
        scorecard: String,
        sic: Int,
        fye: String,
        float: String?,
        status: String = "ACTIVE",
        inactiveReason: String? = null,
        cyclical: Boolean = false,
        belowRetainCount: Int = 0,
    ) {
        jdbc.update(
            "INSERT INTO companies (id, cik, name, country, reporting_standard, sic_code, sic_description, " +
                "scorecard_model, cyclical, fiscal_year_end, public_float, public_float_as_of, public_float_source, " +
                "status, inactive_reason, inactive_since, below_retain_count, first_seen_at, last_evaluated_at, " +
                "universe_rules_version) VALUES (?, ?, ?, 'US', 'US_GAAP', ?, 'Industry', ?, ?, ?, ?::numeric, " +
                "?::date, ?, ?, ?, ?::date, ?, '2026-12-01T02:00:00Z', '2026-12-08T02:00:00Z', 'universe-rules@1.0.0')",
            id,
            cik,
            name,
            sic,
            scorecard,
            cyclical,
            fye,
            float,
            float?.let { "2024-06-28" },
            float?.let { "EDGAR" },
            status,
            inactiveReason,
            inactiveReason?.let { "2026-12-08" },
            belowRetainCount,
        )
    }

    private fun listing(
        company: UUID,
        ticker: String,
        exchange: String,
        delistedOn: LocalDate? = null,
    ): UUID {
        val id = UUID.randomUUID()
        jdbc.update(
            "INSERT INTO listings (id, company_id, exchange_mic, ticker, currency, is_primary, sec_order, " +
                "listed_from, delisted_on) VALUES (?, ?, ?, ?, 'USD', true, 1, '2026-12-01', ?)",
            id,
            company,
            exchange,
            ticker,
            delistedOn,
        )
        return id
    }

    private fun filing(
        company: UUID,
        accession: String,
        form: String,
        filedOn: String,
        periodEnd: String,
    ) {
        jdbc.update(
            "INSERT INTO filings (accession_number, company_id, form, filed_on, period_end, source) " +
                "VALUES (?, ?, ?, ?::date, ?::date, 'EDGAR')",
            accession,
            company,
            form,
            filedOn,
            periodEnd,
        )
    }

    @Suppress("LongParameterList")
    private fun fact(
        company: UUID,
        key: String,
        fiscalYear: Int,
        periodStart: String?,
        periodEnd: String,
        value: String,
        accession: String,
        unit: String = "USD",
        currency: String? = "USD",
        concept: String = "us-gaap:Revenues",
        fallback: Boolean = false,
        periodKind: String = "ANNUAL",
        changeKind: String = "ORIGINAL",
        derivedFrom: List<String>? = null,
    ) {
        jdbc.update(
            "INSERT INTO financial_facts (id, company_id, fact_key, period_kind, fiscal_year, period_start, " +
                "period_end, value, unit, currency, concept, is_fallback, derived_from, accession_number, filed_on, " +
                "source, retrieved_at, rules_version, change_kind) SELECT ?, ?, ?, ?, ?, ?::date, ?::date, " +
                "?::numeric, ?, ?, ?, ?, string_to_array(?, ','), accession_number, filed_on, 'EDGAR', " +
                "'2026-12-08T04:00:00Z', 'fact-rules@1.0.0', ? FROM filings WHERE accession_number = ?",
            UUID.randomUUID(),
            company,
            key,
            periodKind,
            fiscalYear,
            periodStart,
            periodEnd,
            value,
            unit,
            currency,
            concept,
            fallback,
            derivedFrom?.joinToString(","),
            changeKind,
            accession,
        )
    }

    @Suppress("LongParameterList")
    private fun gap(
        company: UUID,
        key: String,
        fiscalYear: Int,
        reason: String,
        checkName: String? = null,
        raw: String? = null,
        accession: String? = null,
    ) {
        jdbc.update(
            "INSERT INTO fact_gaps (company_id, fact_key, fiscal_year, reason, check_name, raw_value, raw_unit, " +
                "accession_number, rules_version) VALUES (?, ?, ?, ?, ?, ?::numeric, ?, ?, 'fact-rules@1.0.0')",
            company,
            key,
            fiscalYear,
            reason,
            checkName,
            raw,
            raw?.let { "USD" },
            accession,
        )
    }

    @Suppress("LongParameterList")
    private fun coverage(
        company: UUID,
        minCoreYears: Int,
        lastFiscalYearEnd: String,
        lastFiled: String,
        notReported: Int = 0,
        noMappedLine: Int = 0,
        failedCheck: Int = 0,
        staleAfter: String = "2099-12-31",
    ) {
        jdbc.update(
            "INSERT INTO company_coverage (company_id, core_years, min_core_years, gaps_not_reported, " +
                "gaps_no_mapped_line, gaps_failed_check, first_fiscal_year, last_fiscal_year, last_fiscal_year_end, " +
                "last_annual_filed_on, fundamentals_stale_after, rules_version, computed_at) " +
                "VALUES (?, jsonb_build_object('revenue', ?::int), ?, ?, ?, ?, " +
                "extract(year FROM ?::date)::int - ? + 1, extract(year FROM ?::date)::int, ?::date, ?::date, " +
                "?::date, 'fact-rules@1.0.0', '2026-12-08T04:30:00Z')",
            company,
            minCoreYears,
            minCoreYears,
            notReported,
            noMappedLine,
            failedCheck,
            lastFiscalYearEnd,
            minCoreYears,
            lastFiscalYearEnd,
            lastFiscalYearEnd,
            lastFiled,
            staleAfter,
        )
    }

    companion object {
        const val AAPL_FY2022: String = "0000320193-22-000108"
        const val AAPL_FY2023: String = "0000320193-23-000106"
        const val AAPL_FY2023_AMENDED: String = "0000320193-24-000010"
        const val AAPL_FY2024: String = "0000320193-24-000123"
        const val JPM_FY2024: String = "0000019617-25-000270"
        const val BRK_FY2024: String = "0000950170-25-024789"
        const val BRK_FY2009: String = "0000950123-10-018310"
        const val NVDA_FY2023: String = "0001045810-23-000017"
        const val NVDA_FY2024: String = "0001045810-24-000029"
        const val NVDA_FY2025: String = "0001045810-25-000023"
        const val GONE_FY2024: String = "0000001001-25-000001"
        const val META_FY2021: String = "0001326801-22-000018"
        const val META_FY2023: String = "0001326801-24-000012"
        const val META_TRANSITION: String = "0001326801-24-000049"
    }
}
