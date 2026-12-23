# Room and Compose ship their own consumer rules. Keep the backup format stable.
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }

# WorkManager instantiates workers by class name from persisted state.
-keep class com.preppilot.app.notifications.ReminderWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
