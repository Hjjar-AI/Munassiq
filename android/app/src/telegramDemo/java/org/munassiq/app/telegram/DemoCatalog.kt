package org.munassiq.app.telegram

import android.content.res.Resources
import org.munassiq.app.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.temporal.ChronoUnit

private enum class DemoTopic(val id: String, val label: Int, val speaker: Int) {
    PSYCHIATRY("psychiatry", R.string.demo_psychiatry, R.string.demo_psychiatry_speaker),
    PSYCHOLOGY("psychology", R.string.demo_psychology, R.string.demo_psychology_speaker),
    TRAINING("clinical-training", R.string.demo_training, R.string.demo_training_speaker)
}

internal fun demoCategories(resources: Resources) =
    DemoTopic.entries.map { Category(it.id, resources.getString(it.label)) }

internal fun demoListings(resources: Resources, sampleTime: Instant): List<Listing> {
    val centre = resources.getString(R.string.demo_education_centre)
    val clinic = resources.getString(R.string.demo_clinic)
    val online = resources.getString(R.string.demo_online)
    val educationPin = MapPin(33.5138, 36.2765)
    val clinicPin = MapPin(33.515, 36.279)
    val weekdayHours = ServiceHours("Asia/Damascus", DayOfWeek.entries
        .filter { it != DayOfWeek.FRIDAY }
        .associateWith { listOf(HoursWindow(8 * 60, 13 * 60), HoursWindow(15 * 60, 18 * 60)) })
    val eveningHours = ServiceHours("Asia/Damascus", listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)
        .associateWith { listOf(HoursWindow(16 * 60, 20 * 60)) })

    fun lecture(
        id: String, title: Int, description: Int, topic: DemoTopic, startHour: Long, durationHours: Long = 1,
        pin: MapPin? = null, handout: Boolean = false
    ): Listing {
        val start = sampleTime.plus(startHour, ChronoUnit.HOURS)
        val page = "https://example.org/demo/$id"
        return Listing(
            id = id, kind = ListingKind.EVENT, title = resources.getString(title),
            description = resources.getString(description), location = if (pin == null) online else centre,
            start = start, end = start.plus(durationHours, ChronoUnit.HOURS), mapPin = pin,
            categoryIds = setOf(topic.id), speaker = resources.getString(topic.speaker),
            topic = resources.getString(topic.label), contacts = listOf("mailto:education@example.org"),
            online = if (pin == null) "$page/stream" else "",
            registration = if (start >= sampleTime) "$page/register" else "",
            pdf = if (handout) "$page/handout.pdf" else ""
        )
    }

    fun service(
        id: String, title: Int, description: Int, topic: DemoTopic, type: ServiceType,
        pin: MapPin? = null, hours: ServiceHours? = null, price: String = ""
    ) = Listing(
        id = id, kind = ListingKind.SERVICE, title = resources.getString(title),
        description = resources.getString(description), location = if (pin == null) online else clinic,
        mapPin = pin, categoryIds = setOf(topic.id), serviceType = type, hours = hours, price = price,
        currency = if (price.isEmpty()) "" else "USD", contacts = listOf("mailto:$id@example.org"),
        online = if (pin == null) "https://example.org/demo/$id" else ""
    )

    return listOf(
        lecture("event-1", R.string.demo_workshop_title, R.string.demo_workshop_description,
            DemoTopic.PSYCHIATRY, 5, 2, educationPin, handout = true),
        lecture("event-2", R.string.demo_meetup_title, R.string.demo_meetup_description, DemoTopic.PSYCHOLOGY, 29),
        lecture("event-3", R.string.demo_sleep_title, R.string.demo_sleep_description,
            DemoTopic.PSYCHOLOGY, 33, pin = educationPin),
        lecture("event-4", R.string.demo_interview_title, R.string.demo_interview_description,
            DemoTopic.TRAINING, 53, 2, educationPin, handout = true),
        lecture("event-5", R.string.demo_adhd_title, R.string.demo_adhd_description, DemoTopic.PSYCHIATRY, 78),
        lecture("event-6", R.string.demo_trauma_title, R.string.demo_trauma_description, DemoTopic.PSYCHOLOGY, 104),
        lecture("event-7", R.string.demo_ethics_title, R.string.demo_ethics_description,
            DemoTopic.TRAINING, 133, pin = educationPin),
        lecture("event-8", R.string.demo_older_title, R.string.demo_older_description, DemoTopic.PSYCHIATRY, 155),
        lecture("event-9", R.string.demo_research_title, R.string.demo_research_description,
            DemoTopic.TRAINING, 179, pin = educationPin, handout = true),
        lecture("event-long", R.string.demo_long_workshop, R.string.demo_long_workshop_description,
            DemoTopic.PSYCHOLOGY, 197, 3, handout = true),
        lecture("event-archive", R.string.demo_previous_workshop, R.string.demo_previous_workshop_description,
            DemoTopic.PSYCHIATRY, -72, 2, educationPin),
        lecture("event-archive-2", R.string.demo_assessment_title, R.string.demo_assessment_description, DemoTopic.TRAINING, -120),
        service("service-1", R.string.demo_psychiatry_clinic_title, R.string.demo_psychiatry_clinic_description,
            DemoTopic.PSYCHIATRY, ServiceType.CLINIC, clinicPin, weekdayHours, "25"),
        service("service-2", R.string.demo_psychology_clinic_title, R.string.demo_psychology_clinic_description,
            DemoTopic.PSYCHOLOGY, ServiceType.CONTACT, hours = eveningHours),
        service("service-3", R.string.demo_child_title, R.string.demo_child_description,
            DemoTopic.PSYCHIATRY, ServiceType.CLINIC, clinicPin, eveningHours),
        service("service-4", R.string.demo_neuropsychology_title, R.string.demo_neuropsychology_description,
            DemoTopic.PSYCHOLOGY, ServiceType.CLINIC, clinicPin, weekdayHours),
        service("service-5", R.string.demo_family_title, R.string.demo_family_description,
            DemoTopic.PSYCHOLOGY, ServiceType.CLINIC, clinicPin, eveningHours),
        service("service-6", R.string.demo_sleep_service_title, R.string.demo_sleep_service_description,
            DemoTopic.PSYCHOLOGY, ServiceType.CONTACT, hours = weekdayHours),
        service("service-7", R.string.demo_supervision_title, R.string.demo_supervision_description,
            DemoTopic.TRAINING, ServiceType.CONTACT, hours = eveningHours),
        service("service-8", R.string.demo_memory_title, R.string.demo_memory_description,
            DemoTopic.PSYCHIATRY, ServiceType.CLINIC, clinicPin, weekdayHours)
    )
}
