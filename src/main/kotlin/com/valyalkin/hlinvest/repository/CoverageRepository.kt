package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.CoverageCompany
import com.valyalkin.hlinvest.model.CoverageIssue
import com.valyalkin.hlinvest.model.CoverageSummary
import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.FactGapCount
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.ScorecardModel
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Read-only coverage over active companies (002 data-model.md `company_coverage`). The worker
 * writes the rows; "stale" is decided here against [today] at read time (research R-115).
 */
@Repository
class CoverageRepository(
    private val jdbc: JdbcClient,
) {
    fun summary(today: LocalDate): CoverageSummary =
        jdbc
            .sql(
                "SELECT EXISTS (SELECT 1 FROM company_coverage) AS loaded, count(*) AS active, " +
                    "count(*) FILTER (WHERE v.min_core_years >= $TEN_YEARS) AS ten, " +
                    "count(*) FILTER (WHERE v.min_core_years < $TEN_YEARS) AS short, " +
                    "count(*) FILTER (WHERE v.fundamentals_stale_after < :today) AS stale, " +
                    "count(*) FILTER (WHERE c.size_unknown) AS size_unknown, max(v.computed_at) AS computed_at " +
                    "FROM companies c LEFT JOIN company_coverage v ON v.company_id = c.id WHERE c.status = 'ACTIVE'",
            ).param("today", today)
            .query { rs, _ ->
                CoverageSummary(
                    loaded = rs.getBoolean("loaded"),
                    activeCompanies = rs.getInt("active"),
                    companiesWithTenYears = rs.getInt("ten"),
                    shortHistoryCompanies = rs.getInt("short"),
                    staleCompanies = rs.getInt("stale"),
                    sizeUnknownCompanies = rs.getInt("size_unknown"),
                    gapsByFact = emptyList(),
                    computedAt = rs.getObject("computed_at", OffsetDateTime::class.java)?.toInstant(),
                )
            }.single()

    /** Gaps of active companies, only for facts that apply to the company's scorecard, most first. */
    fun gapsByFact(): List<FactGapCount> =
        jdbc
            .sql(
                "SELECT g.fact_key, " +
                    "count(*) FILTER (WHERE g.reason = 'NOT_REPORTED') AS not_reported, " +
                    "count(*) FILTER (WHERE g.reason = 'NO_MAPPED_LINE') AS no_mapped_line, " +
                    "count(*) FILTER (WHERE g.reason = 'FAILED_CHECK') AS failed_check " +
                    "FROM fact_gaps g JOIN companies c ON c.id = g.company_id AND c.status = 'ACTIVE' " +
                    "JOIN fact_definitions d ON d.key = g.fact_key AND c.scorecard_model = ANY (d.scorecards) " +
                    "GROUP BY g.fact_key ORDER BY count(*) DESC, g.fact_key",
            ).query { rs, _ ->
                FactGapCount(
                    factKey = rs.getString("fact_key"),
                    notReported = rs.getInt("not_reported"),
                    noMappedLine = rs.getInt("no_mapped_line"),
                    failedCheck = rs.getInt("failed_check"),
                )
            }.list()

    fun findPage(
        issue: CoverageIssue,
        today: LocalDate,
        offset: Long,
        limit: Int,
    ): List<CoverageCompany> =
        jdbc
            .sql(
                "SELECT c.id, c.name, c.scorecard_model, l.exchange_mic, l.ticker, " +
                    "coalesce(v.min_core_years, 0) AS min_core_years, " +
                    "coalesce(v.gaps_not_reported + v.gaps_no_mapped_line + v.gaps_failed_check, 0) AS gap_count, " +
                    "v.last_fiscal_year_end, v.last_annual_filed_on, " +
                    "coalesce(v.fundamentals_stale_after < :today, false) AS stale " +
                    "FROM $FROM WHERE ${where(issue)} ORDER BY lower(c.name), c.id LIMIT :limit OFFSET :offset",
            ).params(mapOf("today" to today, "limit" to limit, "offset" to offset))
            .query { rs, _ ->
                CoverageCompany(
                    companyId = rs.getObject("id", UUID::class.java),
                    name = rs.getString("name"),
                    primaryListing = Listing(ExchangeMic.valueOf(rs.getString("exchange_mic")), rs.getString("ticker")),
                    scorecardModel = ScorecardModel.valueOf(rs.getString("scorecard_model")),
                    minCoreYears = rs.getInt("min_core_years"),
                    gapCount = rs.getInt("gap_count"),
                    lastFiscalYearEnd = rs.getObject("last_fiscal_year_end", LocalDate::class.java),
                    lastAnnualFiledOn = rs.getObject("last_annual_filed_on", LocalDate::class.java),
                    stale = rs.getBoolean("stale"),
                )
            }.list()

    fun count(
        issue: CoverageIssue,
        today: LocalDate,
    ): Long =
        jdbc
            .sql(
                "SELECT count(*) FROM $FROM WHERE ${where(issue)}",
            ).params(mapOf("today" to today))
            .query(Long::class.java)
            .single()

    /** Fixed SQL per issue; nothing from the request is interpolated. */
    private fun where(issue: CoverageIssue): String =
        "c.status = 'ACTIVE' AND " +
            when (issue) {
                CoverageIssue.SHORT_HISTORY -> "v.min_core_years < $TEN_YEARS"
                CoverageIssue.GAPS -> "v.gaps_not_reported + v.gaps_no_mapped_line + v.gaps_failed_check > 0"
                CoverageIssue.STALE -> "v.fundamentals_stale_after < :today"
                CoverageIssue.SIZE_UNKNOWN -> "c.size_unknown"
            }

    private companion object {
        const val TEN_YEARS = 10

        /** Every active company has one primary listing (universe rules); the live one comes first. */
        const val FROM =
            "companies c LEFT JOIN company_coverage v ON v.company_id = c.id " +
                "JOIN LATERAL (SELECT exchange_mic, ticker FROM listings WHERE company_id = c.id AND is_primary " +
                "ORDER BY delisted_on IS NOT NULL, sec_order LIMIT 1) l ON true"
    }
}
