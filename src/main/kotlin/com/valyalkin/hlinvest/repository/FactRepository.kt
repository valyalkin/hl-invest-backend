package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.ChangeKind
import com.valyalkin.hlinvest.model.DataSource
import com.valyalkin.hlinvest.model.FactGap
import com.valyalkin.hlinvest.model.FactValue
import com.valyalkin.hlinvest.model.FilingRef
import com.valyalkin.hlinvest.model.GapReason
import com.valyalkin.hlinvest.model.PeriodKind
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.LocalDate
import java.util.UUID

/**
 * Read-only access to a company's facts and gaps (002 data-model.md, research R-116). The worker
 * is the only writer.
 */
@Repository
class FactRepository(
    private val jdbc: JdbcClient,
) {
    /**
     * Every row filed on or before [asOf]: the latest per period is its value then, the earlier
     * ones its history. Uses `ix_financial_facts_as_of`. A version in `fact_exclusions` (wrong
     * in scale, 003 T117) is left out entirely.
     */
    fun valuesAsOf(
        companyId: UUID,
        cik: Int,
        asOf: LocalDate,
    ): List<FactValue> =
        jdbc
            .sql(
                "SELECT f.*, g.form FROM financial_facts f JOIN filings g USING (accession_number) " +
                    "WHERE f.company_id = :company AND f.filed_on <= :asOf " +
                    "AND NOT EXISTS (SELECT 1 FROM fact_exclusions x WHERE x.fact_id = f.id) " +
                    "ORDER BY f.fact_key, f.period_end, f.filed_on, f.accession_number",
            ).param("company", companyId)
            .param("asOf", asOf)
            .query { rs, _ -> rs.toValue(cik) }
            .list()

    /** Fact keys counted in shares (`fact_definitions.unit_kind = 'SHARES'`): the ones splits change. */
    fun shareFactKeys(): Set<String> =
        jdbc
            .sql("SELECT key FROM fact_definitions WHERE unit_kind = 'SHARES'")
            .query { rs, _ -> rs.getString(1) }
            .list()
            .toSet()

    /**
     * The listing whose splits apply to the company's share facts (003 R-212): the listed class
     * named by `companies.share_class_basis` (by its latest cover-page symbol), else the primary
     * listing. Null when the basis class is not listed, so no split applies.
     */
    fun basisListing(companyId: UUID): UUID? {
        val basis =
            jdbc
                .sql("SELECT share_class_basis FROM companies WHERE id = :company")
                .param("company", companyId)
                .query { rs, _ -> rs.getString(1) }
                .optional()
                .orElse(null)
        val sql =
            if (basis == null) {
                "SELECT id FROM listings WHERE company_id = :company AND is_primary " +
                    "ORDER BY delisted_on IS NULL DESC, listed_from DESC LIMIT 1"
            } else {
                "SELECT l.id FROM listings l WHERE l.company_id = :company AND l.ticker = (" +
                    "SELECT s.trading_symbol FROM class_share_counts s WHERE s.company_id = :company " +
                    "AND s.class_member = :basis AND s.trading_symbol IS NOT NULL " +
                    "ORDER BY s.filed_on DESC LIMIT 1) ORDER BY l.delisted_on IS NULL DESC LIMIT 1"
            }
        var statement = jdbc.sql(sql).param("company", companyId)
        if (basis != null) statement = statement.param("basis", basis)
        return statement
            .query { rs, _ -> rs.getObject(1, UUID::class.java) }
            .optional()
            .orElse(null)
    }

    fun gaps(
        companyId: UUID,
        cik: Int,
    ): List<FactGap> =
        jdbc
            .sql(
                "SELECT x.*, g.form, g.filed_on FROM fact_gaps x " +
                    "LEFT JOIN filings g ON g.accession_number = x.accession_number " +
                    "WHERE x.company_id = :company ORDER BY x.fact_key, x.fiscal_year",
            ).param("company", companyId)
            .query { rs, _ ->
                val accession = rs.getString("accession_number")
                val form = rs.getString("form")
                FactGap(
                    factKey = rs.getString("fact_key"),
                    fiscalYear = rs.getInt("fiscal_year"),
                    reason = GapReason.valueOf(rs.getString("reason")),
                    checkName = rs.getString("check_name"),
                    rawValue = rs.getBigDecimal("raw_value"),
                    rawUnit = rs.getString("raw_unit"),
                    filing =
                        if (accession != null && form != null) {
                            FilingRef(accession, form, rs.getObject("filed_on", LocalDate::class.java), cik)
                        } else {
                            null
                        },
                )
            }.list()

    private fun ResultSet.toValue(cik: Int): FactValue =
        FactValue(
            factKey = getString("fact_key"),
            periodKind = PeriodKind.valueOf(getString("period_kind")),
            fiscalYear = getInt("fiscal_year"),
            periodStart = getObject("period_start", LocalDate::class.java),
            periodEnd = getObject("period_end", LocalDate::class.java),
            value = getBigDecimal("value").stripTrailingZeros(),
            unit = getString("unit"),
            currency = getString("currency"),
            concept = getString("concept"),
            fallback = getBoolean("is_fallback"),
            derivedFrom = getArray("derived_from")?.let { (it.array as Array<*>).map(Any?::toString) },
            source = DataSource.valueOf(getString("source")),
            changeKind = ChangeKind.valueOf(getString("change_kind")),
            filing =
                FilingRef(
                    getString("accession_number"),
                    getString("form"),
                    getObject("filed_on", LocalDate::class.java),
                    cik,
                ),
            shareClassBasis = getString("share_class_basis"),
        )
}
