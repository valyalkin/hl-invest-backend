package com.valyalkin.hlinvest.error

import org.springframework.http.HttpStatus
import java.util.UUID

/**
 * The 003 problem reasons (contracts/openapi.yaml of 003-prices-fx). Like 002's, they keep the
 * generic category URNs; a client branches on `details.reason`.
 */
class ListingNotFoundException(
    listingId: UUID,
) : BusinessException(
        HttpStatus.NOT_FOUND,
        "Listing $listingId was not found",
        mapOf("reason" to REASON, "resource" to "listing", "listingId" to listingId),
    ) {
    companion object {
        const val REASON: String = "listing-not-found"
    }
}

/**
 * The base currency in `PATCH /api/v1/users/me` is not one the app supports (FR-018). 422 with the
 * `errors` entry for the body field. The rejected value is not echoed (it is request-body input).
 */
class UnsupportedBaseCurrencyException(
    supported: List<String>,
) : ValidationException(
        listOf(
            FieldViolation(
                "#/baseCurrency",
                "baseCurrency",
                "Supported",
                "must be one of ${supported.joinToString(", ")}",
            ),
        ),
        mapOf("reason" to REASON, "supported" to supported.joinToString(",")),
    ) {
    companion object {
        const val REASON: String = "unsupported-base-currency"
    }
}

/** `PATCH /users/me` before `PUT /users/me` created the caller's record. 404. */
class UserNotFoundException :
    BusinessException(
        HttpStatus.NOT_FOUND,
        "The caller has no user record yet; call PUT /api/v1/users/me first",
        mapOf("resource" to "user", "reason" to "user-not-found"),
    )
