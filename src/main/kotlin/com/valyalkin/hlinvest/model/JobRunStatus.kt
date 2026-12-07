package com.valyalkin.hlinvest.model

/**
 * The worker stores [RUNNING], [SUCCEEDED] and [FAILED]. [TIMED_OUT] is never stored: the backend
 * reports a [RUNNING] run older than its job's maximum duration as timed out (FR-028).
 */
enum class JobRunStatus {
    RUNNING,
    SUCCEEDED,
    FAILED,
    TIMED_OUT,
}
