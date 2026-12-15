# Preserve names persisted by WorkManager and Glance across upgrades.
-keep class com.pulsetask.app.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keepnames class com.pulsetask.app.** extends androidx.glance.appwidget.GlanceAppWidget
-keepattributes SourceFile,LineNumberTable
