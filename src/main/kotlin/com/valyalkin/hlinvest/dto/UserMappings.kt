package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.User

/** `subject` is deliberately not mapped: the Auth0 subject never leaves the backend. */
fun User.toResponse(): UserProfileResponse =
    UserProfileResponse(id, displayName, email, avatarUrl, baseCurrency, firstSeenAt, lastSeenAt)
