package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.model.UpsertResult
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
}
