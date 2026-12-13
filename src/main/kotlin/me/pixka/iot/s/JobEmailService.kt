package me.pixka.iot.s

import me.pixka.iot.d.Job
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.stereotype.Service
import java.util.Date
import java.util.concurrent.Executors

@Service
class JobEmailService(
    @Autowired(required = false)
    private val mailSender: JavaMailSender? = null,
    @Value("\${spring.mail.username:noreply@iot.local}")
    private val fromAddress: String = "noreply@iot.local",
) {
    private val executor = Executors.newVirtualThreadPerTaskExecutor()

    fun sendNotificationIfNeeded(job: Job, status: String, message: String? = null) {
        val email = job.email?.trim()
        if (email.isNullOrBlank()) {
            return
        }

        val isComplete = status.equals("COMPLETE", ignoreCase = true)
        val isError = status.equals("ERROR", ignoreCase = true)

        if (isComplete && job.notify_on_complete != true) {
            return
        }
        if (isError && job.notify_on_error != true) {
            return
        }

        if (!isComplete && !isError) {
            return
        }

        executor.submit {
            try {
                sendEmail(job, email, status, message)
            } catch (e: Exception) {
                logger.error("Failed to send job email notification for Job ${job.id}: ${e.message}", e)
            }
        }
    }

    private fun sendEmail(job: Job, recipientEmail: String, status: String, message: String?) {
        val jobName = job.name ?: "Job #${job.id}"
        val deviceName = job.device?.name ?: "Device #${job.device_id ?: "N/A"}"
        val jobTypeName = job.jobtype?.name ?: "N/A"
        val subject = "[IoT Job Alert] Job \"$jobName\" (#${job.id}) - $status"

        val bodyText = buildString {
            appendLine("IoT Job Notification")
            appendLine("--------------------")
            appendLine("Job ID: ${job.id}")
            appendLine("Job Name: $jobName")
            appendLine("Status: $status")
            appendLine("Device: $deviceName")
            appendLine("Job Type: $jobTypeName")
            appendLine("Time: ${Date()}")
            if (!message.isNullOrBlank()) {
                appendLine("Message / Details: $message")
            }
            if (!job.description.isNullOrBlank()) {
                appendLine("Description: ${job.description}")
            }
        }

        if (mailSender == null) {
            logger.warn("JavaMailSender is not configured. Email notification skipped for Job ${job.id} ($status) to $recipientEmail. Content:\n$bodyText")
            return
        }

        val mailMessage = SimpleMailMessage().apply {
            setFrom(fromAddress)
            setTo(*recipientEmail.split(",").map { it.trim() }.filter { it.isNotBlank() }.toTypedArray())
            setSubject(subject)
            setText(bodyText)
        }

        mailSender.send(mailMessage)
        logger.info("Sent job email notification ($status) for Job ${job.id} to $recipientEmail")
    }

    companion object {
        private val logger = LoggerFactory.getLogger(JobEmailService::class.java)
    }
}
