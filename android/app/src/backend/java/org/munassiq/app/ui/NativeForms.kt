package org.munassiq.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.json.JSONObject
import org.munassiq.app.R

/** Native fields for existing endpoints; never an editable JSON/API console. */
data class Field(val key: String, val type: String = "text", val choices: List<String> = emptyList(), val optional: Boolean = false)

/** [note] explains something the form leaves out, and [link] is where to do that instead. */
data class FormSpec(
    val path: String, val method: String, val title: String, val fields: List<Field>, val initial: JSONObject = JSONObject(),
    val note: Int? = null, val link: Screen? = null
)

/** A published event keeps these. Only rescheduling can change them, because it also tells the people registered. */
private val timing = setOf("starts_at", "duration_minutes", "time_zone", "recurrence", "occurrence_count")

object NativeForms {
    fun account(kind: String) = when (kind) {
        "signup" -> FormSpec("auth/signup/", "POST", "signup", listOf(Field("name"), Field("email"), Field("password", "password"), Field("language", "choice", listOf("ar", "en")), Field("consent", "boolean")))
        "forgot" -> FormSpec("auth/password/forgot/", "POST", "forgot", listOf(Field("email")))
        "profile" -> FormSpec("me/", "PATCH", "profile", listOf(Field("name"), Field("language", "choice", listOf("ar", "en"))))
        "password" -> FormSpec("me/password/change/", "POST", "password", listOf(Field("current_password", "password"), Field("password", "password")))
        "email" -> FormSpec("me/email/change/", "POST", "email", listOf(Field("email"), Field("password", "password")))
        "delete_account" -> FormSpec("me/", "DELETE", "delete_account", listOf(Field("password", "password"), Field("confirm", "boolean")))
        "feedback" -> FormSpec("feedback/", "POST", "feedback", listOf(Field("text", "long")))
        "apply" -> FormSpec("organizer-requests/", "POST", "apply", listOf(Field("name"), Field("workplace"), Field("reason", "long"), Field("credential", "credential")))
        "organizer_profile" -> FormSpec("me/organizer-profile/", "PATCH", "organizer_profile", listOf(Field("bio", "long", optional = true), Field("photo_id", "image", optional = true)))
        else -> FormSpec("me/notification-preferences/", "PATCH", "preferences", listOf(Field("language", "choice", listOf("ar", "en")), Field("time_zone", "zone"), Field("reminders", "boolean"), Field("announcements", "boolean"), Field("followed_events", "boolean"), Field("follow_delivery", "choice", listOf("instant", "daily")), Field("quiet_start", optional = true), Field("quiet_end", optional = true)))
    }

    /** [scheduled] is the next date of an event that is already published. */
    fun content(kind: String, id: Long? = null, initial: JSONObject = JSONObject(), scheduled: Long? = null): FormSpec {
        val event = kind == "event"
        val common = listOf(Field("description", "long"), Field("country_id", "countries"), Field("city_id", "cities", optional = event), Field("category_ids", "categories"), Field("time_zone", "zone"), Field("latitude", "number", optional = event), Field("longitude", "number", optional = event), Field("contact_person", optional = true), Field("contact_scope", "choice", listOf("personal", "organization")), Field("phone", optional = true), Field("image_ids", "images", optional = true))
        val specific = if (event) listOf(Field("title"), Field("starts_at", "date"), Field("duration_minutes", "number"), Field("speaker_name"), Field("topic"), Field("mode", "choice", listOf("in_person", "online", "both")), Field("online_url", optional = true), Field("registration_contact", optional = true), Field("registration_url", optional = true), Field("address", optional = true), Field("service_id", "services", optional = true), Field("seat_limit", "number"), Field("registration_deadline", "date", optional = true), Field("cancellation_cutoff_minutes", "number"), Field("recurrence", "choice", listOf("none", "weekly", "monthly")), Field("occurrence_count", "number"), Field("pdf_id", "pdf", optional = true))
            else listOf(Field("name"), Field("type", "choice", listOf("clinic", "center", "contact_office", "service_at_place")), Field("address"), Field("hours", "hours", optional = true), Field("price", "number", optional = true), Field("currency_id", "currencies", optional = true))
        val fields = (specific + common).filter { !event || scheduled == null || it.key !in timing }
        return FormSpec("${kind}s/" + (id?.let { "$it/" } ?: ""), if (id == null) "POST" else "PATCH",
            if (id == null) "new_$kind" else "edit_$kind", fields, initial,
            note = R.string.reschedule_note.takeIf { event && scheduled != null },
            link = scheduled?.takeIf { event }?.let { occurrenceScreen(it) })
    }

    /** Starts from the date and length being changed, so saving without touching the length keeps it. */
    internal fun reschedule(date: EventDate): FormSpec {
        val initial = JSONObject().put("time_zone", date.zoneId)
        if (date.start != null) initial.put("starts_at", date.start.atZone(date.zone).toLocalDateTime().toString())
        if (date.start != null && date.end != null) initial.put("duration_minutes", (date.end.epochSecond - date.start.epochSecond) / 60)
        return FormSpec("occurrences/${date.id}/reschedule/", "POST", "reschedule",
            listOf(Field("starts_at", "date"), Field("duration_minutes", "number"), Field("time_zone", "zone")), initial)
    }

    fun duplicate(id: Long, payload: JSONObject, zone: String) = FormSpec("events/$id/duplicate/", "POST", "duplicate",
        listOf(Field("title", optional = true), Field("starts_at", "date"), Field("time_zone", "zone")),
        JSONObject().put("title", payload.text("title")).put("time_zone", zone))

    fun report(id: Long) = FormSpec("reports/", "POST", "report",
        listOf(Field("reason", "choice", listOf("spam", "wrong_info", "other")), Field("text", "long", optional = true)), JSONObject().put("item_id", id))

    fun removeRegistration(id: Long) = FormSpec("organizer/registrations/$id/remove/", "POST", "remove_registration", listOf(Field("reason", "long")))
}

@Composable
internal fun formSubmitLabel(spec: FormSpec): String = when {
    spec.title == "signup" -> stringResource(R.string.create_account_action)
    spec.title == "report" -> stringResource(R.string.send_report_action)
    spec.title == "feedback" -> stringResource(R.string.send_feedback_action)
    spec.title == "delete_account" -> stringResource(R.string.delete_my_account_action)
    spec.title == "apply" -> stringResource(R.string.send_request_action)
    spec.title in setOf("forgot", "email") -> stringResource(R.string.send_link_action)
    spec.title == "duplicate" -> stringResource(R.string.duplicate_listing_action)
    spec.title in setOf("new_event", "new_service") -> stringResource(R.string.new_listing_action)
    spec.method == "POST" -> label(spec.title)
    else -> stringResource(R.string.save_changes)
}
