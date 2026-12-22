package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.Split
import com.valyalkin.hlinvest.model.SplitRatio
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.util.UUID

/** Read-only access to stored splits (003 data-model.md `corporate_actions`). */
@Repository
class CorporateActionRepository(
    private val jdbc: JdbcClient,
) {
    /** The listing's splits effective on or before [through], oldest first. */
    fun splits(
        listingId: UUID,
        through: LocalDate,
    ): List<Split> =
        jdbc
            .sql(
                "SELECT effective_date, ratio_numerator, ratio_denominator FROM corporate_actions " +
                    "WHERE listing_id = :id AND kind = 'SPLIT' AND effective_date <= :through ORDER BY effective_date",
            ).param("id", listingId)
            .param("through", through)
            .query { rs, _ ->
                Split(
                    rs.getObject("effective_date", LocalDate::class.java),
                    SplitRatio.of(
                        rs.getBigDecimal("ratio_numerator").toBigIntegerExact(),
                        rs.getBigDecimal("ratio_denominator").toBigIntegerExact(),
                    ),
                )
            }.list()
}
