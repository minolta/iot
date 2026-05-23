package me.pixka.iot.c

import me.pixka.iot.o.TestDataSeedResult
import me.pixka.iot.s.TestDataSeeder
import org.springframework.stereotype.Component
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/rest/iot/dev")
class TestDataControl(private val seeder: TestDataSeeder) {

    @CrossOrigin
    @PostMapping("/seed-test-data")
    fun seedTestData(@RequestParam(defaultValue = "false") force: Boolean): TestDataSeedResult =
        seeder.seedHumidityTestData(force)
}

@Component
@ConditionalOnProperty(name = ["iot.seed-test-data"], havingValue = "true")
class TestDataStartupSeeder(private val seeder: TestDataSeeder) {

    @EventListener(ApplicationReadyEvent::class)
    fun onReady() {
        seeder.seedHumidityTestData()
    }
}
