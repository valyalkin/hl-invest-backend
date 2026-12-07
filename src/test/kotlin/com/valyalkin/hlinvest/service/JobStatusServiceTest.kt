package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.error.NotFoundException
import com.valyalkin.hlinvest.model.Job
import com.valyalkin.hlinvest.model.JobRun
import com.valyalkin.hlinvest.model.JobRunStatus
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.model.RunCounts
import com.valyalkin.hlinvest.repository.JobRepository
import com.valyalkin.hlinvest.repository.JobRunRepository
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/** FR-028 / data-model.md "Derived by the backend", with a fixed clock. */
class JobStatusServiceTest {
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val jobs = mockk<JobRepository>()
    private val runs = mockk<JobRunRepository>()
    private val service = JobStatusService(jobs, runs, clock)

    private fun job(registeredAgo: Duration = Duration.ofDays(30)) =
        Job(JOB_ID, "heartbeat", "Heartbeat", Duration.ofHours(48), Duration.ofHours(1), now.minus(registeredAgo))

    private fun run(
        status: JobRunStatus,
        startedAgo: Duration,
        took: Duration? = Duration.ofSeconds(1),
        reason: String? = null,
    ): JobRun {
        val started = now.minus(startedAgo)
        return JobRun(
            UUID.randomUUID(),
            "heartbeat",
            status,
            started,
            took?.let { started.plus(it) },
            RunCounts(0, 0, 0),
            reason,
            "dev",
        )
    }

    private fun statusOf(
        job: Job,
        latest: JobRun?,
        lastSuccess: JobRun?,
    ) = run {
        every { jobs.findPage(0, 20) } returns listOf(job)
        every { jobs.count() } returns 1
        every { runs.findLatest(listOf("heartbeat")) } returns listOfNotNull(latest).associateBy { it.jobName }
        every { runs.findLastSucceeded(listOf("heartbeat")) } returns
            listOfNotNull(lastSuccess).associateBy { it.jobName }
        service.listJobs(0, 20).items.single()
    }

    @Test
    fun `a running run younger than the maximum duration stays RUNNING`() {
        val running = run(JobRunStatus.RUNNING, Duration.ofMinutes(59), took = null)

        val status = statusOf(job(), running, null)

        assertThat(status.latestRun?.status).isEqualTo(JobRunStatus.RUNNING)
        assertThat(status.latestRun?.failureReason).isNull()
        assertThat(status.latestRun?.duration).isNull()
    }

    @Test
    fun `a running run older than the maximum duration is TIMED_OUT with a reason`() {
        val running = run(JobRunStatus.RUNNING, Duration.ofMinutes(61), took = null)

        val status = statusOf(job(), running, null)

        assertThat(status.latestRun?.status).isEqualTo(JobRunStatus.TIMED_OUT)
        assertThat(status.latestRun?.failureReason).isEqualTo("Timed out")
        assertThat(status.latestRun?.finishedAt).isNull()
    }

    @Test
    fun `a success 47 hours ago is not stale, 49 hours ago is`() {
        val recent = run(JobRunStatus.SUCCEEDED, Duration.ofHours(47))
        val old = run(JobRunStatus.SUCCEEDED, Duration.ofHours(49))

        assertThat(statusOf(job(), recent, recent).stale).isFalse()
        assertThat(statusOf(job(), old, old).stale).isTrue()
    }

    @Test
    fun `a job that never ran is stale only once staleAfter has passed since it was registered`() {
        assertThat(statusOf(job(registeredAgo = Duration.ofHours(1)), null, null).stale).isFalse()
        assertThat(statusOf(job(registeredAgo = Duration.ofHours(49)), null, null).stale).isTrue()
    }

    @Test
    fun `a latest failure with a success within 48 hours is not stale and keeps the last success`() {
        val success = run(JobRunStatus.SUCCEEDED, Duration.ofHours(25))
        val failure = run(JobRunStatus.FAILED, Duration.ofHours(1), reason = "Stopped by the platform")

        val status = statusOf(job(), failure, success)

        assertThat(status.stale).isFalse()
        assertThat(status.latestRun?.status).isEqualTo(JobRunStatus.FAILED)
        assertThat(status.lastSuccessfulRun).isEqualTo(success)
    }

    @Test
    fun `the duration is finish minus start`() {
        val success = run(JobRunStatus.SUCCEEDED, Duration.ofHours(2), took = Duration.ofMillis(812))

        assertThat(statusOf(job(), success, success).latestRun?.duration).isEqualTo(Duration.ofMillis(812))
    }

    @Test
    fun `the job page reports its paging facts`() {
        every { jobs.findPage(20, 20) } returns emptyList()
        every { jobs.count() } returns 21
        every { runs.findLatest(emptyList()) } returns emptyMap()
        every { runs.findLastSucceeded(emptyList()) } returns emptyMap()

        val page = service.listJobs(1, 20)

        assertThat(page.items).isEmpty()
        assertThat(page.totalPages).isEqualTo(2)
        assertThat(Page<Int>(emptyList(), 0, 20, 0).totalPages).isZero()
    }

    @Test
    fun `runs of an unknown job are a not-found with the job id`() {
        val unknown = UUID.randomUUID()
        every { jobs.findById(unknown) } returns null

        assertThatThrownBy { service.listRuns(unknown, 0, 20) }
            .isInstanceOf(NotFoundException::class.java)
            .satisfies({
                assertThat(
                    (it as NotFoundException).details,
                ).containsEntry("resource", "job").containsEntry("jobId", unknown)
            })
    }

    @Test
    fun `runs are listed with the read-time rules applied`() {
        val stuck = run(JobRunStatus.RUNNING, Duration.ofHours(2), took = null)
        every { jobs.findById(JOB_ID) } returns job()
        every { runs.findPage("heartbeat", 0, 20) } returns listOf(stuck)
        every { runs.count("heartbeat") } returns 1

        val page = service.listRuns(JOB_ID, 0, 20)

        assertThat(page.items.single().status).isEqualTo(JobRunStatus.TIMED_OUT)
        assertThat(page.totalElements).isEqualTo(1)
    }

    private companion object {
        val JOB_ID: UUID = UUID.fromString("3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18")
    }
}
