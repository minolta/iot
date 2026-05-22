package me.pixka.iot

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class IotApplication

fun main(args: Array<String>) {
	runApplication<IotApplication>(*args)
}
