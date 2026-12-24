package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.error.UnsupportedBaseCurrencyException
import com.valyalkin.hlinvest.error.UserNotFoundException
import com.valyalkin.hlinvest.model.BaseCurrency
import com.valyalkin.hlinvest.model.UpsertResult
import com.valyalkin.hlinvest.model.User
import com.valyalkin.hlinvest.model.VerifiedIdentity
import com.valyalkin.hlinvest.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UserService(
    private val users: UserRepository,
) {
    /** Creates the caller's record on first use, refreshes it on every later call (FR-012, FR-013). */
    @Transactional
    fun ensureProfile(identity: VerifiedIdentity): UpsertResult = users.upsert(identity)

    /** Changes the caller's base currency (003 FR-018). Only the caller's own row. */
    @Transactional
    fun updateBaseCurrency(
        identity: VerifiedIdentity,
        code: String,
    ): User {
        val currency =
            BaseCurrency.entries.firstOrNull { it.name == code }
                ?: throw UnsupportedBaseCurrencyException(BaseCurrency.entries.map { it.name })
        return users.updateBaseCurrency(identity.subject, currency) ?: throw UserNotFoundException()
    }

    /** The caller's base currency for converted amounts; USD before the caller's first visit. */
    @Transactional(readOnly = true)
    fun baseCurrency(identity: VerifiedIdentity): BaseCurrency =
        users.baseCurrency(identity.subject) ?: BaseCurrency.USD
}
