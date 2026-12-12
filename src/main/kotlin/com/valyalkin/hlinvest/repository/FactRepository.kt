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
     * ones its history. Uses `ix_financial_facts_as_of`.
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
                    "ORDER BY f.fact_key, f.period_end, f.filed_on, f.accession_number",
            ).param("company", companyId)
            .param("asOf", asOf)
            .query { rs, _ -> rs.toValue(cik) }
            .list()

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
        )
}
