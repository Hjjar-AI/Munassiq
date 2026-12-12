package org.munassiq.app.telegram

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.munassiq.app.withDisplayLanguage
import java.time.Instant

class TelegramActivity : ComponentActivity() {
    private val model: TelegramModel by viewModels()

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withDisplayLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TelegramScreen(model) { language ->
                getSharedPreferences("display", MODE_PRIVATE).edit().putString("language", language).apply()
                recreate()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refreshOnResume()
    }
}

internal data class TelegramView(
    val workspace: Workspace = Workspace(),
    val demo: Boolean = false,
    val busy: Boolean = true,
    val ready: Boolean = false,
    val error: Problem? = null,
    val simulated: DemoAction? = null
)

class TelegramModel(app: Application) : AndroidViewModel(app) {
    private lateinit var mode: TelegramMode
    private val view = MutableStateFlow(TelegramView())
    internal val state = view.asStateFlow()
    internal fun now() = if (::mode.isInitialized) mode.session.now() else Instant.now()

    init {
        viewModelScope.launch {
            try {
                mode = withContext(Dispatchers.IO) { createTelegramMode(getApplication()) }
                view.value = TelegramView(mode.session.state, mode.demo, busy = false, ready = true)
                if (mode.session.state.connection != null && !mode.demo) refreshOnResume()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                view.value = TelegramView(busy = false, error = Problem.INVALID)
            }
        }
    }

    internal suspend fun mapPreview(pin: MapPin) = mode.mapPreview(pin)

    internal fun refreshOnResume() {
        if (::mode.isInitialized && !mode.demo && view.value.workspace.connection != null)
            execute { session.refresh() }
    }

    internal fun execute(after: () -> Unit = {}, action: suspend TelegramMode.() -> Unit) {
        val before = view.value
        if (!before.ready || before.busy) return
        view.value = before.copy(busy = true, error = null, simulated = null)
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { mode.action() }
                null
            } catch (error: CancellationException) {
                throw error
            } catch (error: CatalogFailure) {
                error.problem
            } catch (_: java.io.IOException) {
                Problem.CONNECTION
            } catch (_: java.time.DateTimeException) {
                Problem.INPUT
            } catch (_: Exception) {
                Problem.INVALID
            }
            view.value = before.copy(workspace = mode.session.state, busy = false, error = result, simulated = null)
            if (result == null) after()
        }
    }

    internal fun openInvite(uri: Uri, password: String) = execute {
        val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.readBounded(32 * 1024)
            ?: throw CatalogFailure(Problem.INVALID)
        importInvite(bytes, password)
    }

    internal fun saveInvite(uri: Uri, actor: String?, password: String) = execute {
        val bytes = exportInvite(actor, password)
        val output = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
            ?: throw CatalogFailure(Problem.INVALID)
        output.use { it.write(bytes) }
    }

    internal fun simulate(action: DemoAction) = execute(after = { view.value = view.value.copy(simulated = action) }) {
        demoAction(action)
    }
}
