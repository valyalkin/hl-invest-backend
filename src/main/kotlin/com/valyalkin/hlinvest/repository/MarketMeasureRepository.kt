package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.CompanyMeasure
import com.valyalkin.hlinvest.model.EnterpriseValue
import com.valyalkin.hlinvest.model.EvReason
import com.valyalkin.hlinvest.model.EvStatus
import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.HighWindow
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.ListingMeasure
import com.valyalkin.hlinvest.model.MarketLatest
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Read-only access to the worker's stored measures (003 data-model.md). The backend never computes
 * a measure: it returns the row the system stored for a trading day (spec FR-007a).
 */
@Repository
class MarketMeasureRepository(
    private val jdbc: JdbcClient,
) {
    /** The company row for the latest trading day on or before [asOf]. */
    fun companyMeasure(
        companyId: UUID,
        asOf: LocalDate,
    ): CompanyMeasure? =
        jdbc
            .sql(
                "SELECT * FROM company_market_measures WHERE company_id = :id AND trade_date <= :asOf " +
                    "ORDER BY trade_date DESC LIMIT 1",
            ).param("id", companyId)
            .param("asOf", asOf)
            .query { rs, _ ->
                CompanyMeasure(
                    companyId = rs.getObject("company_id", UUID::class.java),
                    tradeDate = rs.getObject("trade_date", LocalDate::class.java),
                    marketCap = rs.getBigDecimal("market_cap"),
                    currency = rs.getString("market_cap_currency"),
                    partial = rs.getBoolean("market_cap_partial"),
                    missingClasses = (rs.getArray("missing_classes").array as Array<*>).map(Any?::toString),
                    assumedClasses = (rs.getArray("assumed_classes").array as Array<*>).map(Any?::toString),
                    sharesAsOf = rs.getObject("shares_as_of", LocalDate::class.java),
                    enterpriseValue =
                        rs.enterpriseValue().copy(
                            totalDebt = rs.getBigDecimal("total_debt"),
                            cash = rs.getBigDecimal("cash"),
                            debtFiscalYear = rs.getObject("debt_fiscal_year") as Int?,
                            cashFiscalYear = rs.getObject("cash_fiscal_year") as Int?,
                        ),
                    rulesVersion = rs.getString("rules_version"),
                )
            }.optional()
            .orElse(null)

    /** Each live listing's row for its latest trading day on or before [asOf], primary first. */
    fun listingMeasures(
        companyId: UUID,
        asOf: LocalDate,
    ): List<ListingMeasure> =
        jdbc
            .sql(
                "SELECT l.id, l.exchange_mic, l.ticker, l.currency, l.is_primary, m.* FROM listings l " +
                    "CROSS JOIN LATERAL (SELECT * FROM listing_market_measures x WHERE x.listing_id = l.id " +
                    "AND x.trade_date <= :asOf ORDER BY x.trade_date DESC LIMIT 1) m " +
                    "WHERE l.company_id = :id AND l.delisted_on IS NULL ORDER BY l.is_primary DESC, l.sec_order",
            ).param("id", companyId)
            .param("asOf", asOf)
            .query { rs, _ ->
                ListingMeasure(
                    listingId = rs.getObject("id", UUID::class.java),
                    listing = Listing(ExchangeMic.valueOf(rs.getString("exchange_mic")), rs.getString("ticker")),
                    primary = rs.getBoolean("is_primary"),
                    tradeDate = rs.getObject("trade_date", LocalDate::class.java),
                    close = rs.getBigDecimal("close"),
                    currency = rs.getString("currency"),
                    high52w = rs.getBigDecimal("high_52w"),
                    high52wDate = rs.getObject("high_52w_date", LocalDate::class.java),
                    drawdown = rs.getBigDecimal("drawdown"),
                    highWindow = HighWindow.valueOf(rs.getString("high_window_kind")),
                    adtvUsd = rs.getBigDecimal("adtv_usd"),
                    rulesVersion = rs.getString("rules_version"),
                )
            }.list()

    /**
     * The Companies list row of each company that has one, for a page of companies. `stale` counts
     * trading days after the row's date up to [today] (one grouped query for the page).
     */
    fun latest(
        companyIds: Collection<UUID>,
        today: LocalDate,
        staleTradingDays: Int,
    ): Map<UUID, MarketLatest> =
        if (companyIds.isEmpty()) {
            emptyMap()
        } else {
            jdbc
                .sql(
                    "SELECT m.*, cm.rules_version, (SELECT count(*) FROM trading_days t WHERE t.market = 'US' " +
                        "AND t.trade_date > m.trade_date AND t.trade_date <= :today) AS days_since " +
                        "FROM company_market_latest m LEFT JOIN company_market_measures cm " +
                        "ON cm.company_id = m.company_id AND cm.trade_date = m.trade_date " +
                        "WHERE m.company_id IN (:ids)",
                ).param("ids", companyIds)
                .param("today", today)
                .query { rs, _ ->
                    rs.getObject("company_id", UUID::class.java) to
                        MarketLatest(
                            tradeDate = rs.getObject("trade_date", LocalDate::class.java),
                            close = rs.getBigDecimal("close"),
                            currency = rs.getString("currency"),
                            drawdown = rs.getBigDecimal("drawdown"),
                            high52w = rs.getBigDecimal("high_52w"),
                            high52wDate = rs.getObject("high_52w_date", LocalDate::class.java),
                            highWindow = HighWindow.valueOf(rs.getString("high_window_kind")),
                            marketCap = rs.getBigDecimal("market_cap"),
                            marketCapPartial = rs.getBoolean("market_cap_partial"),
                            marketCapAssumed = rs.getBoolean("market_cap_assumed"),
                            enterpriseValue = rs.enterpriseValue(),
                            adtvUsd = rs.getBigDecimal("adtv_usd"),
                            updatedAt = rs.getObject("updated_at", OffsetDateTime::class.java).toInstant(),
                            rulesVersion = rs.getString("rules_version"),
                            stale = rs.getInt("days_since") > staleTradingDays,
                        )
                }.list()
                .toMap()
        }

    /** Trading days after [after] up to and including [through]. */
    fun tradingDaysBetween(
        after: LocalDate,
        through: LocalDate,
    ): Int =
        jdbc
            .sql(
                "SELECT count(*) FROM trading_days WHERE market = 'US' AND trade_date > :after " +
                    "AND trade_date <= :through",
            ).param("after", after)
            .param("through", through)
            .query(Int::class.java)
            .single()

    private fun ResultSet.enterpriseValue(): EnterpriseValue =
        EnterpriseValue(
            status = EvStatus.valueOf(getString("ev_status")),
            value = getBigDecimal("enterprise_value"),
            reason = getString("ev_reason")?.let(EvReason::valueOf),
            debtReviewedNone = getBoolean("debt_reviewed_none"),
        )
}
