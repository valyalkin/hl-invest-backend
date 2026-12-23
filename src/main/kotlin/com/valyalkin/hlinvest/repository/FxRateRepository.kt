package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.FxDay
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.LocalDate

/** ECB reference rates as the worker stored them (`fx_rates`, 003 R-215). Read only. */
@Repository
class FxRateRepository(
    private val jdbc: JdbcClient,
) {
    /** The latest ECB date on or before [date] that has every one of [quotes], with those rates. */
    fun latestOnOrBefore(
        date: LocalDate,
        quotes: Set<String>,
    ): FxDay? {
        if (quotes.isEmpty()) return FxDay(date, emptyMap())
        val rows =
            jdbc
                .sql(LATEST)
                .param("date", date)
                .param("quotes", quotes.toList())
                .param("count", quotes.size)
                .query { rs, _ ->
                    Triple(
                        rs.getObject("rate_date", LocalDate::class.java),
                        rs.getString("quote"),
                        rs.getBigDecimal("rate"),
                    )
                }.list()
        if (rows.isEmpty()) return null
        return FxDay(
            rows.first().first,
            rows.associate { (_, quote, rate) ->
                quote.trim() to rate.stripTrailingZeros()
            },
        )
    }

    /** The newest stored ECB date, for a conversion that has none on or before its date. */
    fun latestDate(): LocalDate? =
        jdbc
            .sql("SELECT max(rate_date) FROM fx_rates WHERE base = 'EUR'")
            .query(LocalDate::class.java)
            .optional()
            .orElse(null)

    private companion object {
        val LATEST =
            """
            WITH day AS (
              SELECT rate_date FROM fx_rates
              WHERE base = 'EUR' AND quote IN (:quotes) AND rate_date <= :date
              GROUP BY rate_date HAVING count(*) = :count
              ORDER BY rate_date DESC LIMIT 1
            )
            SELECT f.rate_date, f.quote, f.rate FROM fx_rates f JOIN day USING (rate_date)
            WHERE f.base = 'EUR' AND f.quote IN (:quotes)
            """.trimIndent()
    }
}
