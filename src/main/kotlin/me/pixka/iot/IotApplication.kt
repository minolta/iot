package me.pixka.iot

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

@EnableScheduling
@SpringBootApplication
class IotApplication

fun main(args: Array<String>) {
	runApplication<IotApplication>(*args)
}
