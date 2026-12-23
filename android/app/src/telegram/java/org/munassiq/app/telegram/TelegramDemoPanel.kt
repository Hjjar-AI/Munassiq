package org.munassiq.app.telegram

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import org.munassiq.app.ui.*

@Composable
internal fun TelegramDemoPanel(model: TelegramModel, view: TelegramView, onEnrollment: () -> Unit, feedback: (Int) -> Unit) {
    val connection = view.workspace.connection
    val current = view.workspace.published
    if (connection != null && current != null) GroupCard(title = stringResource(R.string.tg_your_role)) {
        GroupCardBody {
            TelegramChoice(stringResource(R.string.tg_your_role),
                listOf("" to stringResource(R.string.tg_reader), ownerId to stringResource(R.string.tg_owner)) +
                    current.editors.map { it.id to it.name }, connection.actor.orEmpty()) { key ->
                model.execute { session.demoActor(key.takeIf(String::isNotBlank)) }
            }
        }
    }
    GroupCard(title = stringResource(R.string.tg_demo_time_connection)) {
        GroupCardBody {
            Text(stringResource(R.string.tg_demo_clock_value, telegramMoment(LocalContext.current, model.now())))
            for ((action, title) in listOf(DemoAction.ADVANCE to R.string.tg_demo_advance, DemoAction.OFFLINE to R.string.tg_demo_offline))
                OutlinedButton(enabled = !view.busy, onClick = { model.simulate(action) }) { Text(stringResource(title)) }
        }
    }
    GroupCard(title = stringResource(R.string.tg_demo_failures)) {
        GroupCardBody {
            for ((action, title) in listOf(DemoAction.RACE to R.string.tg_demo_race, DemoAction.INTERRUPT to R.string.tg_demo_interrupt,
                DemoAction.RESET to R.string.tg_demo_reset)) {
                OutlinedButton(enabled = !view.busy, onClick = { model.simulate(action) }) { Text(stringResource(title)) }
                if (action == DemoAction.INTERRUPT) Text(stringResource(R.string.tg_demo_interrupt_help))
            }
            OutlinedButton(enabled = !view.busy, onClick = onEnrollment) {
                Text(stringResource(R.string.tg_demo_enroll))
            }
        }
    }
    LaunchedEffect(view.simulated) { if (view.simulated != null) feedback(R.string.tg_demo_applied) }
}
