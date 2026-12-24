package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.MetricDefinition
import com.valyalkin.hlinvest.model.ScorecardModel
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** The Metrics guide text (`fact_definitions`, filled by `R__fact_definitions.sql`). */
@Repository
class FactDefinitionRepository(
    private val jdbc: JdbcClient,
) {
    /** Statement groups in the guide's order, then `sort_order`. */
    fun findPage(
        offset: Long,
        limit: Int,
    ): List<MetricDefinition> =
        jdbc
            .sql(
                "SELECT * FROM fact_definitions ORDER BY array_position(ARRAY['INCOME_STATEMENT', " +
                    "'BALANCE_SHEET', 'CASH_FLOW', 'SHARES', 'FINANCIALS', 'REIT', 'MARKET']::varchar[], " +
                    "statement_group), sort_order, key LIMIT :limit OFFSET :offset",
            ).param("limit", limit)
            .param("offset", offset)
            .query { rs, _ ->
                MetricDefinition(
                    key = rs.getString("key"),
                    name = rs.getString("name"),
                    statementGroup = rs.getString("statement_group"),
                    sortOrder = rs.getInt("sort_order"),
                    shortMeaning = rs.getString("short_meaning"),
                    explanation = rs.getString("explanation"),
                    feeds = rs.getString("feeds"),
                    scorecards =
                        (
                            rs
                                .getArray(
                                    "scorecards",
                                ).array as Array<*>
                        ).map { ScorecardModel.valueOf(it.toString()) },
                    unitKind = rs.getString("unit_kind"),
                    optional = rs.getBoolean("is_optional"),
                )
            }.list()

    fun count(): Long = jdbc.sql("SELECT count(*) FROM fact_definitions").query(Long::class.java).single()
}
