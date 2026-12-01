package app.simplifymy.gallery.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf

class PhotoWidgetRefresh(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val appWidgetId = inputData.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        showNextPhoto(applicationContext, GlanceAppWidgetManager(applicationContext).getGlanceIdBy(appWidgetId))
        return Result.success()
    }
}

fun scheduleRefresh(context: Context, appWidgetId: Int, refresh: PhotoRefresh) {
    val period = refresh.period ?: return cancelRefresh(context, appWidgetId)
    val request = PeriodicWorkRequestBuilder<PhotoWidgetRefresh>(period)
        .setInputData(workDataOf(AppWidgetManager.EXTRA_APPWIDGET_ID to appWidgetId))
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(workName(appWidgetId), ExistingPeriodicWorkPolicy.UPDATE, request)
}

fun cancelRefresh(context: Context, appWidgetId: Int) {
    WorkManager.getInstance(context).cancelUniqueWork(workName(appWidgetId))
}

private fun workName(appWidgetId: Int) = "photo-widget-$appWidgetId"
