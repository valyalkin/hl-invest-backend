package com.valyalkin.hlinvest.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.time.Clock

/**
 * The real UTC clock. Job status compares the clock with times Postgres wrote (`now()` in V2's
 * `registered_at`, rows seeded by the tests), so the two must agree; unit tests use a fixed clock.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestClockConfig {
    @Bean
    @Primary
    fun testClock(): Clock = Clock.systemUTC()
}
