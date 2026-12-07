package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.error.NotFoundException
import com.valyalkin.hlinvest.model.JobRun
import com.valyalkin.hlinvest.model.JobStatus
import com.valyalkin.hlinvest.model.JobStatusRules
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.repository.JobRepository
import com.valyalkin.hlinvest.repository.JobRunRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/**
 * Job status for the Data status page (FR-027, FR-028). Shared system data: any signed-in caller
 * may read it, nobody can change it through the API. Stale and timed-out are derived here, at
 * read time, from the stored runs and the job's thresholds.
 */
@Service
class JobStatusService(
    private val jobs: JobRepository,
    private val runs: JobRunRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun listJobs(
        page: Int,
        size: Int,
    ): Page<JobStatus> {
        val now = clock.instant()
        val pageJobs = jobs.findPage(page.toLong() * size, size)
        val names = pageJobs.map { it.name }
        val latest = runs.findLatest(names)
        val succeeded = runs.findLastSucceeded(names)
        val items =
            pageJobs.map { job ->
                val lastSuccess = succeeded[job.name]
                JobStatus(
                    job = job,
                    latestRun = latest[job.name]?.let { JobStatusRules.effective(it, job, now) },
                    lastSuccessfulRun = lastSuccess,
                    stale = JobStatusRules.isStale(job, lastSuccess, now),
                )
            }
        return Page(items, page, size, jobs.count())
    }

    @Transactional(readOnly = true)
    fun listRuns(
        jobId: UUID,
        page: Int,
        size: Int,
    ): Page<JobRun> {
        val job =
            jobs.findById(jobId)
                ?: throw NotFoundException("Job $jobId was not found", mapOf("resource" to "job", "jobId" to jobId))
        val now = clock.instant()
        val items =
            runs
                .findPage(job.name, page.toLong() * size, size)
                .map { JobStatusRules.effective(it, job, now) }
        return Page(items, page, size, runs.count(job.name))
    }
}
