package com.valyalkin.hlinvest.error

import org.springframework.http.HttpStatus
import java.time.LocalDate
import java.util.UUID

/**
 * The 002 problem reasons (contracts/openapi.yaml of 002-us-universe-fundamentals). Both keep the
 * generic category URNs; a client branches on `details.reason`.
 */
class CompanyNotFoundException(
    companyId: UUID,
) : BusinessException(
        HttpStatus.NOT_FOUND,
        "Company $companyId was not found",
        mapOf("reason" to REASON, "resource" to "company", "companyId" to companyId),
    ) {
    companion object {
        const val REASON: String = "company-not-found"
    }
}

/**
 * `asOf` (the "as known on" date of the point-in-time view) is after today. 422 with the
 * `errors` entry for the query parameter, like any other field the service rejects.
 */
class AsOfInFutureException(
    asOf: LocalDate,
    today: LocalDate,
) : ValidationException(
        listOf(FieldViolation("#/asOf", "asOf", "PastOrPresent", "must be today or earlier")),
        mapOf("reason" to REASON, "asOf" to asOf.toString(), "today" to today.toString()),
    ) {
    companion object {
        const val REASON: String = "as-of-in-future"
    }
}
