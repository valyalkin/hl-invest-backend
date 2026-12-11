package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.Company
import com.valyalkin.hlinvest.model.CompanyFilter
import com.valyalkin.hlinvest.model.CompanySort
import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.DataSource
import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.InactiveReason
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.Money
import com.valyalkin.hlinvest.model.PublicFloat
import com.valyalkin.hlinvest.model.ScorecardModel
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.LocalDate
import java.util.UUID

/**
 * Read-only access to the universe (002 data-model.md). The worker is the only writer; this class
 * has no write method on purpose.
 */
@Repository
class CompanyRepository(
    private val jdbc: JdbcClient,
) {
    fun findPage(
        filter: CompanyFilter,
        sort: CompanySort,
        offset: Long,
        limit: Int,
    ): List<Company> {
        val where = Where.of(filter)
        return jdbc
            .sql("SELECT c.* FROM companies c WHERE ${where.sql} ORDER BY ${orderBy(sort)} LIMIT :limit OFFSET :offset")
            .params(where.params + mapOf("limit" to limit, "offset" to offset))
            .query { rs, _ -> rs.toCompany() }
            .list()
    }

    fun count(filter: CompanyFilter): Long {
        val where = Where.of(filter)
        return jdbc
            .sql("SELECT count(*) FROM companies c WHERE ${where.sql}")
            .params(where.params)
            .query(Long::class.java)
            .single()
    }

    /** Each company's primary listing: the live one, else the most recently delisted one. */
    fun primaryListings(companyIds: Collection<UUID>): Map<UUID, Listing> =
        if (companyIds.isEmpty()) {
            emptyMap()
        } else {
            jdbc
                .sql(
                    "SELECT DISTINCT ON (company_id) company_id, exchange_mic, ticker FROM listings " +
                        "WHERE company_id IN (:ids) AND is_primary " +
                        "ORDER BY company_id, delisted_on IS NOT NULL, delisted_on DESC, sec_order",
                ).param("ids", companyIds)
                .query { rs, _ ->
                    rs.getObject("company_id", UUID::class.java) to
                        Listing(ExchangeMic.valueOf(rs.getString("exchange_mic")), rs.getString("ticker"))
                }.list()
                .toMap()
        }

    /** Distinct fiscal years with an annual fact, for the given companies only (one grouped query). */
    fun yearsAvailable(companyIds: Collection<UUID>): Map<UUID, Int> =
        if (companyIds.isEmpty()) {
            emptyMap()
        } else {
            jdbc
                .sql(
                    "SELECT company_id, count(DISTINCT fiscal_year) AS years FROM financial_facts " +
                        "WHERE company_id IN (:ids) AND period_kind = 'ANNUAL' GROUP BY company_id",
                ).param("ids", companyIds)
                .query { rs, _ -> rs.getObject("company_id", UUID::class.java) to rs.getInt("years") }
                .list()
                .toMap()
        }

    /** The WHERE clause, built from the filters that are set (no `:x IS NULL` tricks: pgjdbc can't type them). */
    private class Where(
        val sql: String,
        val params: Map<String, Any>,
    ) {
        companion object {
            fun of(filter: CompanyFilter): Where {
                val clauses = mutableListOf("c.status = :status")
                val params = mutableMapOf<String, Any>("status" to filter.status.name)
                filter.exchange?.let {
                    clauses +=
                        "EXISTS (SELECT 1 FROM listings l WHERE l.company_id = c.id AND l.is_primary " +
                        "AND l.exchange_mic = :exchange)"
                    params["exchange"] = it.name
                }
                filter.scorecardModel?.let {
                    clauses += "c.scorecard_model = :scorecard"
                    params["scorecard"] = it.name
                }
                filter.cyclical?.let {
                    clauses += "c.cyclical = :cyclical"
                    params["cyclical"] = it
                }
                filter.q?.let {
                    clauses +=
                        "(lower(c.name) LIKE :pattern ESCAPE '\\' " +
                        "OR EXISTS (SELECT 1 FROM listings l " +
                        "WHERE l.company_id = c.id AND lower(l.ticker) = :ticker) " +
                        "OR EXISTS (SELECT 1 FROM listings l JOIN listing_ticker_history h ON h.listing_id = l.id " +
                        "WHERE l.company_id = c.id AND lower(h.ticker) = :ticker))"
                    params["pattern"] = "%" + likeEscape(it.lowercase()) + "%"
                    params["ticker"] = it.lowercase()
                }
                return Where(clauses.joinToString(" AND "), params)
            }

            private fun likeEscape(text: String): String =
                text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        }
    }

    private fun orderBy(sort: CompanySort): String =
        when (sort) {
            CompanySort.NAME_ASC -> "lower(c.name) ASC, c.id"
            CompanySort.NAME_DESC -> "lower(c.name) DESC, c.id"
            CompanySort.FLOAT_DESC -> "c.public_float DESC NULLS LAST, lower(c.name), c.id"
            CompanySort.FLOAT_ASC -> "c.public_float ASC NULLS LAST, lower(c.name), c.id"
        }

    private fun ResultSet.toCompany(): Company {
        val float = getBigDecimal("public_float")
        return Company(
            id = getObject("id", UUID::class.java),
            cik = getInt("cik"),
            name = getString("name"),
            sector = getString("sic_description"),
            scorecardModel = ScorecardModel.valueOf(getString("scorecard_model")),
            cyclical = getBoolean("cyclical"),
            publicFloat =
                float?.let {
                    PublicFloat(
                        Money(it, CURRENCY),
                        getObject("public_float_as_of", LocalDate::class.java),
                        DataSource.valueOf(getString("public_float_source")),
                    )
                },
            sizeUnknown = getBoolean("size_unknown"),
            status = CompanyStatus.valueOf(getString("status")),
            inactiveReason = getString("inactive_reason")?.let(InactiveReason::valueOf),
            inactiveSince = getObject("inactive_since", LocalDate::class.java),
        )
    }

    private companion object {
        /** `companies.public_float` is in USD (research R-103). */
        const val CURRENCY = "USD"
    }
}
