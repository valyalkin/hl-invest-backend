package com.valyalkin.hlinvest

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class HlInvestApplication

fun main(args: Array<String>) {
    runApplication<HlInvestApplication>(*args)
}
