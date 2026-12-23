package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.config.InvestProperties
import com.valyalkin.hlinvest.model.BaseCurrency
import com.valyalkin.hlinvest.model.ConversionUnavailable
import com.valyalkin.hlinvest.model.ConvertedAmount
import com.valyalkin.hlinvest.model.FxDay
import com.valyalkin.hlinvest.repository.FxRateRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate

/** 003 T095, the FX golden test (rule-files.md "FX (backend)", R-216). */
class FxConversionServiceTest {
    private val friday = LocalDate.parse("2026-12-18")
    private val ecbFriday = FxDay(friday, mapOf("USD" to BigDecimal("1.1836"), "CAD" to BigDecimal("1.6243")))
    private val properties = InvestProperties(auth = InvestProperties.Auth())
    private val repository = mockk<FxRateRepository>()
    private val service = FxConversionService(repository, properties)

    private fun convert(
        amount: String,
        on: LocalDate = friday,
        day: FxDay? = ecbFriday,
    ) = FxConversionService.convert(BigDecimal(amount), "USD", BaseCurrency.CAD, on, day, 5)

    @Test
    fun `USD to CAD is EUR-CAD over EUR-USD of the same ECB date, rate to 6 decimals`() {
        val converted = convert("3655210000000.00")

        // 1.6243 / 1.1836 = 1.37233862... -> 1.372339; 3655210000000.00 x 1.372339, half-even to cents.
        assertThat(converted).isEqualTo(
            ConvertedAmount(BigDecimal("5016187236190.00"), BaseCurrency.CAD, BigDecimal("1.372339"), friday),
        )
    }

    @Test
    fun `an amount under 1 keeps 4 decimals`() {
        assertThat(convert("0.5")?.amount).isEqualTo(BigDecimal("0.6862"))
    }

    @Test
    fun `a Saturday amount uses Friday's rates`() {
        assertThat(convert("10.00", on = friday.plusDays(1))?.rateDate).isEqualTo(friday)
    }

    @Test
    fun `a rate 5 days old is used and one 6 days old is not`() {
        assertThat(convert("10.00", on = friday.plusDays(5))).isNotNull()
        assertThat(convert("10.00", on = friday.plusDays(6))).isNull()
        assertThat(convert("10.00", day = null)).isNull()
    }

    @Test
    fun `a day without one of the currencies converts nothing`() {
        assertThat(convert("10.00", day = FxDay(friday, mapOf("USD" to BigDecimal("1.1836"))))).isNull()
    }

    @Test
    fun `the base currency of the amount itself means no conversion and no rate lookup`() {
        val converter = service.converter(BaseCurrency.USD)

        assertThat(converter.convert(BigDecimal("10.00"), "USD", friday)).isNull()
        assertThat(converter.convert(null, "USD", friday)).isNull()
        verify(exactly = 0) { repository.latestOnOrBefore(any(), any()) }
    }

    @Test
    fun `a converter reads the rates of a date once and reports a missing rate with the latest date`() {
        val stale = friday.plusDays(10)
        every { repository.latestOnOrBefore(friday, setOf("USD", "CAD")) } returns ecbFriday
        every { repository.latestOnOrBefore(stale, setOf("USD", "CAD")) } returns ecbFriday
        val converter = service.converter(BaseCurrency.CAD)

        assertThat(converter.convert(BigDecimal("10.000000"), "USD", friday))
            .isEqualTo(ConvertedAmount(BigDecimal("13.72"), BaseCurrency.CAD, BigDecimal("1.372339"), friday))
        converter.convert(BigDecimal("25000000.00"), "USD", friday)
        assertThat(
            converter.convert(BigDecimal("1.00"), "USD", stale),
        ).isEqualTo(ConversionUnavailable(BaseCurrency.CAD, friday))
        verify(exactly = 1) { repository.latestOnOrBefore(friday, any()) }
    }

    @Test
    fun `no rate at all reports the newest stored date`() {
        every { repository.latestOnOrBefore(any(), any()) } returns null
        every { repository.latestDate() } returns null

        assertThat(service.converter(BaseCurrency.CAD).convert(BigDecimal("1.00"), "USD", friday))
            .isEqualTo(ConversionUnavailable(BaseCurrency.CAD, null))
    }
}
