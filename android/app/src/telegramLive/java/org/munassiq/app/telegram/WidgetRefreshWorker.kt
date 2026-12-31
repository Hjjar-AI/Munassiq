package org.munassiq.app.telegram

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal suspend fun requestWidgetRefresh(context: Context, expectedProject: String?) {
    val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
        .setInputData(workDataOf(CatalogWidgets.refreshProject to expectedProject))
    if (Build.VERSION.SDK_INT >= 31) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
    WorkManager.getInstance(context).enqueueUniqueWork("telegram-widget-refresh:${expectedProject.orEmpty()}",
        ExistingWorkPolicy.KEEP, request.build()).await()
}

class WidgetRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val expectedProject = inputData.getString(CatalogWidgets.refreshProject)
        val refreshed = try {
            telegramOperationLock.withLock {
                val mode = createTelegramMode(context)
                val project = mode.session.state.connection?.project
                if (project != null && (expectedProject == null || project == expectedProject)) {
                    mode.session.refresh()
                    mode.updateNotifications()
                }
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        CatalogWidgets.render(context, refreshFailed = !refreshed)
        if (refreshed) Result.success() else Result.failure()
    }
}
