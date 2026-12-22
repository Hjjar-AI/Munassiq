package org.munassiq.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** One open form. Its contents and its submission live in the view model, so this only draws them. */
@Composable fun FormsScreen(model: AppViewModel, spec: FormSpec, done: () -> Unit) {
    val context = LocalContext.current
    val session = remember(spec) { model.session(spec) }
    LaunchedEffect(session) {
        try {
            if (spec.title == "signup" && session.policy == null) session.policy = model.lookup("policies/current/") as JSONObject
            for (field in spec.fields) if (field.type in listOf("countries", "categories", "currencies")) session.choices[field.key] = model.reference(field.type)
        } catch (error: Exception) { session.error = localizedError(context, error) }
    }
    LaunchedEffect(session.finished) {
        if (session.finished) {
            done()
            if (session.restart) (context as? Activity)?.recreate()
        }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) model.attach(session, uri) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = CatalogGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            spec.note?.let { note ->
                InlineBanner(stringResource(note), Tone.Info, actionLabel = label("reschedule").takeIf { spec.link != null }, onAction = {
                    spec.link?.let { model.closeForm(); model.open(it) }
                })
            }
            for (field in spec.fields) key(field.key) {
                FormField(model, session, field) { type ->
                    session.upload = field
                    files.launch(type)
                }
            }
            if (spec.fields.any { it.key == "latitude" }) {
                // Only where the map starts. Following every pick would move it under the reader's finger.
                val start = remember(session) { session.values["latitude"]?.toDoubleOrNull() to session.values["longitude"]?.toDoubleOrNull() }
                Text(label("pick_place"), style = MaterialTheme.typography.titleSmall)
                MapScreen(model, picker = true, initialLatitude = start.first, initialLongitude = start.second,
                    onPick = { latitude, longitude ->
                        session.values["latitude"] = latitude.toString()
                        session.values["longitude"] = longitude.toString()
                    })
            }
            session.policy?.let { PolicyLinks(it) }
        }
        // The save area stays visible while the form scrolls, so validation messages are never off-screen.
        BottomActionBar {
            session.error?.let { message ->
                Box(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                    InlineBanner(message, Tone.Error, live = true, onDismiss = { session.error = null }, dismissDescription = label("close"))
                }
            }
            if (session.similarName) Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                ToggleRow(label("confirm_duplicate"), session.similarConfirmed) { session.similarConfirmed = it }
            }
            ProgressButton(formSubmitLabel(spec), { model.submit(session) }, Modifier.fillMaxWidth(), busy = session.working,
                destructive = spec.title == "delete_account")
        }
    }
}

@Composable
private fun FormField(model: AppViewModel, session: FormSession, field: Field, choose: (String) -> Unit) {
    val arabic = isArabic()
    val value = session.values[field.key].orEmpty()
    val caption = label(field.key) + if (field.optional) " · " + label("optional") else ""
    fun set(text: String) { session.values[field.key] = text }
    fun choices() = session.choices[field.key].orEmpty().map { it.optLong("id").toString() to localName(it, arabic) }
    when (field.type) {
        "boolean" -> Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ToggleRow(caption, value == "true") { set(it.toString()) }
        }
        "choice" -> {
            // "none" means something different for repeating events than for an empty choice.
            val options = field.choices.map { it to label(if (it == "none") "no_recurrence" else it) }
            if (options.size <= 3) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(caption, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChoiceChips(options, value) { set(it) }
            } else CatalogDropdown(caption, value, options) { set(it) }
        }
        "countries", "currencies" -> CatalogDropdown(caption, value, (if (field.optional) listOf("" to label("none")) else emptyList()) + choices()) {
            set(it)
            if (field.type == "countries") session.values["city_id"] = ""
        }
        "categories" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val selected = session.ids(field.key).map(Long::toString).toSet()
            Text(caption, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MultiChoiceChips(choices(), selected) { id, checked ->
                set(JSONArray((if (checked) selected + id else selected - id).map(String::toLong)).toString())
            }
        }
        "cities" -> {
            val country = session.values["country_id"].orEmpty()
            ReferencePicker(model, caption, value, "cities/" + (if (country.isBlank()) "" else "?country=$country"), field.optional) { set(it) }
        }
        "services" -> ReferencePicker(model, caption, value, "services/", field.optional) { set(it) }
        "zone" -> ZonePicker(caption, value) { set(it) }
        "date" -> DateTimeEntry(caption, value, session.zone) { set(it) }
        "hours" -> WeeklyHoursEditor(weeklyHours(runCatching { JSONArray(value) }.getOrNull()), endOfDay = false, title = caption) { set(hoursJson(it).toString()) }
        "image", "images", "pdf", "credential" -> Attachment(model, session, field, caption, choose)
        "password" -> {
            var visible by remember { mutableStateOf(false) }
            CatalogField(caption, value, { set(it) }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
                transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = { PasswordVisibility(visible) { visible = !visible } })
        }
        "number" -> CatalogField(caption, value, { set(it) }, ltr = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        "long" -> CatalogField(caption, value, { set(it) }, singleLine = false, minLines = 3)
        else -> if (field.key in listOf("quiet_start", "quiet_end")) TimeEntry(caption, value) { set(it) }
            else CatalogField(caption, value, { set(it) }, ltr = field.key in listOf("email", "phone", "online_url", "registration_url"),
                keyboard = KeyboardOptions(keyboardType = when (field.key) {
                    "email" -> KeyboardType.Email
                    "phone" -> KeyboardType.Phone
                    "online_url", "registration_url" -> KeyboardType.Uri
                    else -> KeyboardType.Text
                }))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Attachment(model: AppViewModel, session: FormSession, field: Field, caption: String, choose: (String) -> Unit) {
    val several = field.type == "images"
    val photos = if (several) session.ids(field.key) else if (field.type == "image") listOfNotNull(session.values[field.key]?.toLongOrNull()) else emptyList()
    val count = when {
        several -> photos.size
        field.type == "credential" -> if (session.credential != null) 1 else 0
        else -> if (session.values[field.key].isNullOrBlank()) 0 else 1
    }
    val limit = if (session.spec.path.startsWith("events/")) 3 else 5
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(caption, style = MaterialTheme.typography.labelLarge)
            Text("$count · " + label("attachments"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (photos.isNotEmpty()) PhotoGallery(model, photos) { removed ->
                session.values[field.key] = if (several) JSONArray(photos.filter { it != removed }).toString() else ""
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(enabled = !session.working && (!several || count < limit), onClick = {
                    choose(when (field.type) { "pdf" -> "application/pdf"; "credential" -> "*/*"; else -> "image/*" })
                }) { Text(label("choose_file")) }
                if (count > 0) TextButton(onClick = {
                    session.values[field.key] = if (several) "[]" else ""
                    if (field.type == "credential") session.credential = null
                }) { Text(label("remove")) }
            }
        }
    }
}
