package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.PriceListing
import com.valyalkin.hlinvest.model.PricePoint
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/** Read-only access to daily bars (003 data-model.md `price_bars`); the worker is the only writer. */
@Repository
class PriceBarRepository(
    private val jdbc: JdbcClient,
) {
    data class Excluded(
        val count: Int,
        val retrievedAt: Instant?,
    )

    fun listing(id: UUID): PriceListing? =
        jdbc
            .sql("SELECT id, exchange_mic, ticker, currency FROM listings WHERE id = :id")
            .param("id", id)
            .query { rs, _ ->
                PriceListing(
                    id = rs.getObject("id", UUID::class.java),
                    listing = Listing(ExchangeMic.valueOf(rs.getString("exchange_mic")), rs.getString("ticker")),
                    currency = rs.getString("currency"),
                )
            }.optional()
            .orElse(null)

    /** Bars that passed every check, after [after] (all history when null) through [through], oldest first. */
    fun validCloses(
        listingId: UUID,
        after: LocalDate?,
        through: LocalDate,
    ): List<PricePoint> =
        jdbc
            .sql(
                "SELECT trade_date, close FROM price_bars WHERE listing_id = :id AND check_failed IS NULL " +
                    "AND trade_date <= :through ${if (after == null) "" else "AND trade_date > :after "}" +
                    "ORDER BY trade_date",
            ).params(
                buildMap {
                    put("id", listingId)
                    put("through", through)
                    after?.let { put("after", it) }
                },
            ).query {
                rs,
                _,
                ->
                PricePoint(rs.getObject("trade_date", LocalDate::class.java), rs.getBigDecimal("close"))
            }.list()

    /** How many bars in the same window failed a check, and when the newest bar was received. */
    fun excluded(
        listingId: UUID,
        after: LocalDate?,
        through: LocalDate,
    ): Excluded =
        jdbc
            .sql(
                "SELECT count(*) FILTER (WHERE check_failed IS NOT NULL) AS excluded, max(received_at) AS received " +
                    "FROM price_bars WHERE listing_id = :id AND trade_date <= :through " +
                    if (after == null) "" else "AND trade_date > :after",
            ).params(
                buildMap {
                    put("id", listingId)
                    put("through", through)
                    after?.let { put("after", it) }
                },
            ).query { rs, _ ->
                Excluded(rs.getInt("excluded"), rs.getObject("received", OffsetDateTime::class.java)?.toInstant())
            }.single()
}
