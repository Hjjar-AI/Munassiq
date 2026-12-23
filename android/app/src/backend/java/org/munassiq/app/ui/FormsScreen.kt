package org.munassiq.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
