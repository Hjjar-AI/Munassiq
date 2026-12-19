package org.munassiq.app.telegram

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.UUID

@Composable
internal fun TelegramListingEditor(
    listing: Listing?, kind: ListingKind, duplicate: Boolean, categories: List<Category>, busy: Boolean, canSave: Boolean,
    map: suspend (MapPin) -> ImageBitmap?, demo: Boolean, onDirty: (Boolean) -> Unit, onSave: (Listing) -> Unit
) {
    val source = remember { listing }
    val newId = rememberSaveable { UUID.randomUUID().toString() }
    val original = remember(source, duplicate, kind) {
        when { source == null -> Listing(id = newId, kind = kind); duplicate -> source.copy(id = newId); else -> source }
    }
    var title by rememberSaveable { mutableStateOf(original.title) }
    var description by rememberSaveable { mutableStateOf(original.description) }
    var location by rememberSaveable { mutableStateOf(original.location) }
    var start by rememberSaveable { mutableStateOf(original.start?.localText().orEmpty()) }
    var end by rememberSaveable { mutableStateOf(original.end?.localText().orEmpty()) }
    var showDates by rememberSaveable { mutableStateOf(kind == ListingKind.EVENT || original.start != null) }
    var pinText by rememberSaveable { mutableStateOf(original.mapPin?.coordinateText().orEmpty()) }
    var contacts by rememberSaveable { mutableStateOf(original.contactLinks.joinToString("\n")) }
    var selected by rememberSaveable { mutableStateOf(ArrayList(original.categoryIds)) }
    var service by rememberSaveable { mutableStateOf(original.serviceType?.name.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(original.serviceTypeNote) }
    var price by rememberSaveable { mutableStateOf(original.price) }
    var currency by rememberSaveable { mutableStateOf(original.currency) }
    var speaker by rememberSaveable { mutableStateOf(original.speaker) }
    var topic by rememberSaveable { mutableStateOf(original.topic) }
    var online by rememberSaveable { mutableStateOf(original.online) }
    var registration by rememberSaveable { mutableStateOf(original.registration) }
    var pdf by rememberSaveable { mutableStateOf(original.pdf) }
    var hoursZone by rememberSaveable { mutableStateOf(original.hours?.zone ?: "Asia/Damascus") }
    var hours by rememberSaveable { mutableStateOf(ArrayList(DayOfWeek.values().map { day ->
        original.hours?.weekly?.get(day).orEmpty().joinToString("; ") { "${clockMinutes(it.start)}–${clockMinutes(it.end)}" }
    })) }
    var showHours by rememberSaveable { mutableStateOf(original.hours != null) }
    var showMap by rememberSaveable { mutableStateOf(false) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val contactList = contacts.lineSequence().map(String::trim).filter(String::isNotBlank).map { value ->
        when { ':' in value -> value; '@' in value -> "mailto:$value"; else -> "tel:$value" }
    }.distinct().toList()
    val error = stringResource(R.string.tg_form_invalid)
    val first = runCatching { formInstant(start) }
    val last = runCatching { formInstant(end) }
    val pin = remember(pinText) { runCatching { MapPin.fromText(pinText) } }
    val workHours = remember(hours, hoursZone, showHours) { runCatching {
        if (!showHours) null else {
            val windows = DayOfWeek.values().mapIndexedNotNull { index, day ->
                hours[index].trim().takeIf(String::isNotEmpty)?.let { text ->
                    day to text.split(';').map { interval ->
                        val parts = interval.trim().split('–', '-')
                        require(parts.size == 2)
                        HoursWindow(parseClock(parts[0]), parseClock(parts[1]))
                    }
                }
            }.toMap()
            ServiceHours(hoursZone.trim(), windows).also(ServiceHours::validate)
        }
    } }
    val candidate = original.copy(title = title.trim(), description = description.trim(), location = location.trim(),
        start = if (showDates) first.getOrNull() else null, end = if (showDates) last.getOrNull() else null,
        contact = "", contacts = contactList, mapPin = pin.getOrNull(), categoryIds = selected.toSet(),
        serviceType = service.takeIf(String::isNotEmpty)?.let(ServiceType::valueOf), serviceTypeNote = note.trim(),
        hours = workHours.getOrNull(), price = price.trim().asciiDigits(), currency = currency.trim().uppercase(Locale.ROOT), speaker = speaker.trim(),
        topic = topic.trim(), online = online.trim(), registration = registration.trim(), pdf = pdf.trim())
    val dirty = candidate.copy(contact = original.contact, contacts = original.contacts) != original ||
        contactList != original.contactLinks || pin.isFailure || workHours.isFailure || first.isFailure || last.isFailure
    LaunchedEffect(dirty) { onDirty(dirty) }
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val days = (0L..6L).map(WeekFields.of(locale).firstDayOfWeek::plus)
    var hoursDay by rememberSaveable { mutableStateOf(days.first().name) }
    val pickedDay = DayOfWeek.valueOf(hoursDay)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize().imePadding()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(stringResource(R.string.tg_basics))
                BoundedField(R.string.title, title, { title = it }, 160, showErrors, required = true)
                BoundedField(R.string.description, description, { description = it }, 4000, showErrors, multiline = true)
                if (categories.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.tg_category))
                    MultiChoiceChips(categories.map { it.id to it.name }, selected.toSet()) { id, checked ->
                        selected = ArrayList(if (checked) (selected + id).distinct().take(20) else selected - id)
                    }
                }
                Text(stringResource(R.string.tg_privacy_short), style = MaterialTheme.typography.bodySmall)
                SectionHeader(stringResource(R.string.tg_when))
                if (kind == ListingKind.SERVICE) ToggleRow(stringResource(R.string.tg_optional_dates), showDates) { showDates = it }
                if (showDates) {
                    val startError = first.isFailure || kind == ListingKind.EVENT && first.getOrNull() == null
                    val endError = last.isFailure || last.getOrNull()?.let { until -> first.getOrNull()?.let { until <= it } ?: true } == true
                    ListingDateField(stringResource(R.string.tg_date_start), start, if (showErrors && startError) error else null) { value ->
                        start = value
                        if (kind == ListingKind.EVENT && end.isBlank()) end = runCatching { formInstant(value)?.plusSeconds(3600)?.localText().orEmpty() }.getOrDefault("")
                    }
                    ListingDateField(stringResource(R.string.tg_date_end), end, if (showErrors && endError) error else null) { end = it }
                }
                SectionHeader(stringResource(R.string.tg_place))
                BoundedField(R.string.tg_place, location, { location = it }, 300, showErrors)
                CatalogField(stringResource(R.string.tg_pin_input), pinText, { pinText = it }, ltr = true,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                    error = stringResource(R.string.tg_map_coordinates_invalid).takeIf { showErrors && pin.isFailure })
                OutlinedButton(onClick = { showMap = !showMap }) {
                    Text(stringResource(if (showMap) R.string.close else R.string.tg_pick_map))
                }
                if (showMap) MapPicker(pin.getOrNull(), demo, map) { pinText = it.coordinateText(); showMap = false }
                SectionHeader(stringResource(R.string.tg_contacts))
                CatalogField(stringResource(R.string.tg_contacts_hint), contacts, { contacts = it }, singleLine = false, ltr = true,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next), minLines = 2,
                    error = stringResource(R.string.tg_invalid_contact).takeIf { showErrors && (contactList.size > 8 || contactList.any { !validContact(it) }) })
                if (kind == ListingKind.SERVICE) {
                    SectionHeader(stringResource(R.string.tg_service_details))
                    TelegramChoice(stringResource(R.string.tg_service_type), listOf("" to stringResource(R.string.tg_optional)) +
                        ServiceType.entries.map { it.name to stringResource(it.labelId()) }, service) { service = it }
                    BoundedField(R.string.tg_service_note, note, { note = it }, 100, showErrors)
                    ToggleRow(stringResource(R.string.tg_service_hours), showHours) { showHours = it }
                    if (showHours) {
                        CatalogField(stringResource(R.string.tg_hours_timezone), hoursZone, { hoursZone = it }, ltr = true,
                            error = error.takeIf { showErrors && hoursZone.trim() !in ZoneId.getAvailableZoneIds() })
                        TelegramChoice(stringResource(R.string.tg_weekly), days.map { it.name to it.getDisplayName(java.time.format.TextStyle.FULL, locale) },
                            hoursDay) { hoursDay = it }
                        CatalogField(stringResource(R.string.tg_hours_windows), hours[pickedDay.ordinal], { value ->
                            hours = ArrayList(hours).apply { set(pickedDay.ordinal, value) }
                        }, ltr = true, supporting = "09:00–13:00; 14:00–18:00", error = error.takeIf { showErrors && workHours.isFailure })
                    }
                    CatalogField(stringResource(R.string.tg_price), price, { price = it }, ltr = true,
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        error = error.takeIf { showErrors && price.isNotBlank() && !price.asciiDigits().trim().matches(Regex("[0-9]{1,9}(\\.[0-9]{1,2})?")) })
                    CatalogField(stringResource(R.string.tg_currency), currency, { currency = it }, ltr = true,
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        error = error.takeIf { showErrors && (price.isNotBlank() != currency.isNotBlank() || currency.isNotBlank() &&
                            runCatching { java.util.Currency.getInstance(currency.trim().uppercase(Locale.ROOT)) }.isFailure) })
                } else {
                    SectionHeader(stringResource(R.string.tg_event_details))
                    BoundedField(R.string.tg_speaker, speaker, { speaker = it }, 160, showErrors)
                    BoundedField(R.string.tg_topic, topic, { topic = it }, 160, showErrors)
                    for ((key, field) in listOf(R.string.tg_online_link to online, R.string.tg_registration_link to registration, R.string.tg_pdf_link to pdf)) {
                        CatalogField(stringResource(key), field, { input -> when (key) {
                            R.string.tg_online_link -> online = input
                            R.string.tg_registration_link -> registration = input
                            else -> pdf = input
                        } }, ltr = true, error = error.takeIf { showErrors && field.isNotBlank() && !validHttps(field.trim()) },
                            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
                    }
                }
            }
            Surface(tonalElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    if (showErrors) Text(error, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    ProgressButton(stringResource(R.string.tg_save_draft), onClick = {
                        val valid = pin.isSuccess && (!showDates || first.isSuccess && last.isSuccess) && workHours.isSuccess &&
                            runCatching { candidate.validate() }.isSuccess
                        showErrors = !valid
                        if (valid) onSave(candidate)
                    }, Modifier.fillMaxWidth(), canSave, busy)
                }
            }
        }
    }
}

@Composable
private fun BoundedField(caption: Int, value: String, edit: (String) -> Unit, max: Int, showErrors: Boolean,
                         required: Boolean = false, multiline: Boolean = false) {
    CatalogField(stringResource(caption), value, edit, singleLine = !multiline,
        minLines = if (multiline) 3 else 1, keyboard = KeyboardOptions(imeAction = ImeAction.Next),
        error = stringResource(R.string.tg_field_invalid, max).takeIf { showErrors && (value.length > max || required && value.isBlank()) },
        supporting = if (value.length >= max * 4 / 5) "${value.length} / $max" else null)
}

@Composable
private fun ListingDateField(caption: String, value: String, error: String?, change: (String) -> Unit) {
    val context = LocalContext.current
    CatalogField(caption, value, change, error = error, ltr = true, supporting = stringResource(R.string.tg_date_pattern),
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next), trailing = {
            GlyphAction("events", R.string.choose_date_time) {
                val initial = runCatching { formInstant(value)?.atZone(catalogZone)?.toLocalDateTime() }.getOrNull()
                    ?: LocalDateTime.now(catalogZone)
                pickDate(context, initial.toLocalDate()) { chosen ->
                    pickTime(context, initial.toLocalTime()) { time -> change(LocalDateTime.of(chosen, time).format(listingInputFormat)) }
                }
            }
        })
}

private val listingInputFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
private fun Instant.localText() = listingInputFormat.format(atZone(catalogZone))
private fun formInstant(input: String): Instant? = input.trim().asciiDigits().takeIf(String::isNotEmpty)?.let {
    LocalDateTime.parse(it.replace(' ', 'T')).toInstant(catalogZone)
}
internal fun clockMinutes(value: Int): String = "%02d:%02d".format(Locale.ROOT, value / 60, value % 60)
internal fun parseClock(value: String): Int {
    val normalized = value.trim().asciiDigits()
    if (normalized == "24:00" || normalized == "24") return minutesPerDay
    val time = if (':' in normalized) LocalTime.parse(normalized.padStart(5, '0')) else LocalTime.of(normalized.toInt(), 0)
    require(time.second == 0 && time.nano == 0)
    return time.hour * 60 + time.minute
}
private fun MapPin.coordinateText() = "$latitudeText, $longitudeText"

@OptIn(ExperimentalLayoutApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapPicker(initial: MapPin?, demo: Boolean, load: suspend (MapPin) -> ImageBitmap?, select: (MapPin) -> Unit) {
    var lat by rememberSaveable { mutableDoubleStateOf(initial?.latitude ?: 33.5138) }
    var lon by rememberSaveable { mutableDoubleStateOf(initial?.longitude ?: 36.2765) }
    val center = MapPin(lat, lon)
    val viewport = remember(center) { MapViewport.around(center) }
    fun move(pin: MapPin) { lat = pin.latitude; lon = pin.longitude }
    var image by remember(center) { mutableStateOf<ImageBitmap?>(null) }
    var failure by remember(center) { mutableStateOf(false) }
    var request by remember { mutableIntStateOf(0) }
    val mapDescription = stringResource(R.string.tg_pick_map)
    LaunchedEffect(center, request) {
        if (!demo) try {
            image = load(center)
            failure = image == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = true
        }
    }
    Surface(Modifier.fillMaxWidth().aspectRatio(2f), color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium) {
        Box(Modifier.fillMaxSize().pointerInput(center) {
            detectTapGestures { point -> move(viewport.pin(point.x.toDouble() / size.width, point.y.toDouble() / size.height)) }
        }) {
            if (demo) SampleMap(mapDescription)
            else if (image != null) {
                Image(requireNotNull(image), mapDescription, Modifier.fillMaxSize())
                MapMarker(center)
                Surface(Modifier.align(Alignment.BottomEnd), color = MaterialTheme.colorScheme.surface) {
                    Text("© OpenStreetMap contributors", Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                }
            } else if (failure) TextButton(onClick = { failure = false; request++ }, modifier = Modifier.align(Alignment.Center)) {
                Text(stringResource(R.string.tg_map_retry))
            } else CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((key, offset) in listOf(R.string.tg_map_north to (0.5 to -0.5), R.string.tg_map_south to (0.5 to 1.5),
            R.string.tg_map_west to (-0.5 to 0.5), R.string.tg_map_east to (1.5 to 0.5))) {
            TextButton(onClick = { move(viewport.pin(offset.first, offset.second)) }) { Text(stringResource(key)) }
        }
    }
    Text(center.coordinateText())
    Button(onClick = { select(center) }) { Text(stringResource(R.string.tg_use_pin)) }
}
