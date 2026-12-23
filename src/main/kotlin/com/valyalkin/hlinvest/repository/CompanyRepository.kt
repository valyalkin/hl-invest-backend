package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.Company
import com.valyalkin.hlinvest.model.CompanyFilter
import com.valyalkin.hlinvest.model.CompanyRecord
import com.valyalkin.hlinvest.model.CompanySort
import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.DataSource
import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.FormerTicker
import com.valyalkin.hlinvest.model.HistoryStatus
import com.valyalkin.hlinvest.model.InactiveReason
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.ListingDetail
import com.valyalkin.hlinvest.model.ListingLatest
import com.valyalkin.hlinvest.model.Money
import com.valyalkin.hlinvest.model.PrimaryChange
import com.valyalkin.hlinvest.model.PrimaryReason
import com.valyalkin.hlinvest.model.PublicFloat
import com.valyalkin.hlinvest.model.ScorecardModel
import com.valyalkin.hlinvest.model.SizeMeasure
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Read-only access to the universe (002 data-model.md). The worker is the only writer; this class
 * has no write method on purpose.
 */
@Repository
@Suppress("TooManyFunctions") // one read per piece of the list and page; private row mappers count too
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
            .sql(
                "SELECT c.* FROM companies c LEFT JOIN company_market_latest m ON m.company_id = c.id " +
                    "WHERE ${where.sql} ORDER BY ${orderBy(sort)} LIMIT :limit OFFSET :offset",
            ).params(where.params + mapOf("limit" to limit, "offset" to offset))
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

    fun exists(id: UUID): Boolean =
        jdbc
            .sql("SELECT EXISTS (SELECT 1 FROM companies WHERE id = :id)")
            .param("id", id)
            .query(Boolean::class.java)
            .single()

    fun findById(id: UUID): CompanyRecord? =
        jdbc
            .sql("SELECT c.* FROM companies c WHERE c.id = :id")
            .param("id", id)
            .query { rs, _ ->
                CompanyRecord(
                    company = rs.toCompany(),
                    formerNames = (rs.getArray("former_names").array as Array<*>).map(Any?::toString),
                    country = rs.getString("country"),
                    reportingStandard = rs.getString("reporting_standard"),
                    sicCode = rs.getObject("sic_code") as Int?,
                    fiscalYearEnd = rs.getString("fiscal_year_end"),
                    universeRulesVersion = rs.getString("universe_rules_version"),
                    factRulesVersion = rs.getString("facts_loaded_rules_version"),
                    firstSeenAt = rs.instant("first_seen_at") ?: Instant.EPOCH,
                    factsLoadedAt = rs.instant("facts_loaded_at"),
                )
            }.optional()
            .orElse(null)

    /**
     * Every listing of the company, primary first, each with its former tickers oldest first, its
     * latest stored measures (003) and the primary switches it took part in.
     */
    fun listingDetails(companyId: UUID): List<ListingDetail> {
        val changes = primaryChanges(companyId)
        val history =
            jdbc
                .sql(
                    "SELECT h.* FROM listing_ticker_history h JOIN listings l ON l.id = h.listing_id " +
                        "WHERE l.company_id = :id ORDER BY h.valid_from",
                ).param("id", companyId)
                .query { rs, _ ->
                    rs.getObject("listing_id", UUID::class.java) to
                        FormerTicker(
                            rs.getString("ticker"),
                            rs.getObject("valid_from", LocalDate::class.java),
                            rs.getObject("valid_to", LocalDate::class.java),
                        )
                }.list()
                .groupBy({ it.first }, { it.second })
        return jdbc
            .sql(
                "SELECT l.*, m.trade_date AS m_trade_date, m.close AS m_close, m.adtv_usd AS m_adtv, " +
                    "m.rules_version AS m_rules_version FROM listings l LEFT JOIN LATERAL (" +
                    "SELECT * FROM listing_market_measures x WHERE x.listing_id = l.id " +
                    "ORDER BY x.trade_date DESC LIMIT 1) m ON true WHERE l.company_id = :id " +
                    "ORDER BY l.is_primary DESC, l.delisted_on IS NOT NULL, l.sec_order",
            ).param("id", companyId)
            .query { rs, _ ->
                val id = rs.getObject("id", UUID::class.java)
                val currency = rs.getString("currency")
                ListingDetail(
                    id = id,
                    listing = rs.listing(),
                    currency = currency,
                    primary = rs.getBoolean("is_primary"),
                    listedFrom = rs.getObject("listed_from", LocalDate::class.java),
                    delistedOn = rs.getObject("delisted_on", LocalDate::class.java),
                    formerTickers = history[id].orEmpty(),
                    shareClass = rs.getString("share_class_label"),
                    primaryReason = PrimaryReason.valueOf(rs.getString("primary_reason")),
                    historyStatus = rs.historyStatus(),
                    latest =
                        rs.getBigDecimal("m_close")?.let {
                            ListingLatest(
                                close = Money(it, currency),
                                tradeDate = rs.getObject("m_trade_date", LocalDate::class.java),
                                adtv = rs.getBigDecimal("m_adtv")?.let { adtv -> Money(adtv, CURRENCY) },
                                rulesVersion = rs.getString("m_rules_version"),
                            )
                        },
                    primaryHistory = changes.filter { id == it.first || id == it.second }.map { it.third },
                )
            }.list()
    }

    /** The company's primary switches oldest first, each with its previous and new listing ids. */
    private fun primaryChanges(companyId: UUID): List<Triple<UUID, UUID, PrimaryChange>> =
        jdbc
            .sql(
                "SELECT c.*, p.exchange_mic AS p_exchange, p.ticker AS p_ticker, n.exchange_mic AS n_exchange, " +
                    "n.ticker AS n_ticker FROM listing_primary_changes c " +
                    "JOIN listings p ON p.id = c.previous_listing_id JOIN listings n ON n.id = c.new_listing_id " +
                    "WHERE c.company_id = :id ORDER BY c.changed_on, c.id",
            ).param("id", companyId)
            .query { rs, _ ->
                Triple(
                    rs.getObject("previous_listing_id", UUID::class.java),
                    rs.getObject("new_listing_id", UUID::class.java),
                    PrimaryChange(
                        changedOn = rs.getObject("changed_on", LocalDate::class.java),
                        previous = Listing(ExchangeMic.valueOf(rs.getString("p_exchange")), rs.getString("p_ticker")),
                        new = Listing(ExchangeMic.valueOf(rs.getString("n_exchange")), rs.getString("n_ticker")),
                        previousAdtv = rs.getBigDecimal("previous_adtv_usd")?.let { Money(it, CURRENCY) },
                        newAdtv = rs.getBigDecimal("new_adtv_usd")?.let { Money(it, CURRENCY) },
                    ),
                )
            }.list()

    private fun ResultSet.listing(): Listing =
        Listing(ExchangeMic.valueOf(getString("exchange_mic")), getString("ticker"))

    private fun ResultSet.historyStatus(): HistoryStatus =
        when {
            getString("provider_symbol") == null -> HistoryStatus.NOT_IN_PRICE_PROVIDER
            getObject("history_loaded_at") == null -> HistoryStatus.LOADING
            else -> HistoryStatus.LOADED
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

            // 003: market columns from company_market_latest; a company without a value comes last.
            CompanySort.DRAWDOWN_ASC -> "m.drawdown ASC NULLS LAST, lower(c.name), c.id"

            CompanySort.DRAWDOWN_DESC -> "m.drawdown DESC NULLS LAST, lower(c.name), c.id"

            CompanySort.MARKET_CAP_DESC -> "m.market_cap DESC NULLS LAST, lower(c.name), c.id"

            CompanySort.MARKET_CAP_ASC -> "m.market_cap ASC NULLS LAST, lower(c.name), c.id"

            CompanySort.EV_DESC -> "m.enterprise_value DESC NULLS LAST, lower(c.name), c.id"

            CompanySort.EV_ASC -> "m.enterprise_value ASC NULLS LAST, lower(c.name), c.id"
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
            sizeMeasure = SizeMeasure.valueOf(getString("size_measure")),
            sizeBelowSince = getObject("size_below_since", LocalDate::class.java),
            liquidityBelowSince = getObject("liquidity_below_since", LocalDate::class.java),
        )
    }

    private fun ResultSet.instant(column: String): Instant? = getObject(column, OffsetDateTime::class.java)?.toInstant()

    private companion object {
        /** `companies.public_float` is in USD (research R-103). */
        const val CURRENCY = "USD"
    }
}
