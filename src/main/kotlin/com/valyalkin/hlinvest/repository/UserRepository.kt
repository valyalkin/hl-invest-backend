package com.valyalkin.hlinvest.repository

import com.valyalkin.hlinvest.model.BaseCurrency
import com.valyalkin.hlinvest.model.UpsertResult
import com.valyalkin.hlinvest.model.User
import com.valyalkin.hlinvest.model.VerifiedIdentity
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/**
 * One atomic statement creates or refreshes the caller's row (research R-004). Two concurrent
 * first calls cannot both insert: the unique constraint turns the loser into an update, and
 * `xmax = 0` tells which call inserted. No find-then-save, no retry, no 409.
 */
@Repository
class UserRepository(
    private val jdbc: JdbcClient,
) {
    fun upsert(identity: VerifiedIdentity): UpsertResult =
        jdbc
            .sql(UPSERT)
            .param("subject", identity.subject)
            .param("displayName", identity.displayName)
            .param("email", identity.email)
            .param("avatarUrl", identity.avatarUrl)
            .query { rs, _ -> UpsertResult(rs.toUser(), rs.getBoolean("inserted")) }
            .single()

    /** The caller's base currency; null when the caller has no row yet. */
    fun baseCurrency(subject: String): BaseCurrency? =
        jdbc
            .sql("SELECT base_currency FROM users WHERE auth0_subject = :subject")
            .param("subject", subject)
            .query { rs, _ -> BaseCurrency.valueOf(rs.getString("base_currency").trim()) }
            .optional()
            .orElse(null)

    /** Sets the caller's base currency (003 FR-018); only the row of [subject]. Null when there is none. */
    fun updateBaseCurrency(
        subject: String,
        currency: BaseCurrency,
    ): User? =
        jdbc
            .sql(
                "UPDATE users SET base_currency = :currency, version = version + 1 " +
                    "WHERE auth0_subject = :subject RETURNING *",
            ).param("subject", subject)
            .param("currency", currency.name)
            .query { rs, _ -> rs.toUser() }
            .optional()
            .orElse(null)

    private companion object {
        val UPSERT =
            """
            INSERT INTO users (auth0_subject, display_name, email, avatar_url)
            VALUES (:subject, :displayName, :email, :avatarUrl)
            -- base_currency and first_seen_at are never in the update set (FR-022).
            ON CONFLICT (auth0_subject) DO UPDATE SET
              display_name = EXCLUDED.display_name,
              email = EXCLUDED.email,
              avatar_url = EXCLUDED.avatar_url,
              last_seen_at = now(),
              version = users.version + 1
            RETURNING *, (xmax = 0) AS inserted
            """.trimIndent()
    }
}
