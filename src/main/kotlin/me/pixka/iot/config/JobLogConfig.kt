package me.pixka.iot.config

import me.pixka.iot.r.JobRepository
import me.pixka.iot.s.JobResolver
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class JobLogConfig {
    @Bean
    fun jobResolver(jobRepository: JobRepository): JobResolver =
        JobResolver { jobId -> jobRepository.findById(jobId).orElse(null) }
}
