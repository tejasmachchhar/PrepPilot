# Room and Compose ship their own consumer rules. Keep the backup format stable.
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }
