# Keep Room / Glance / Parcelables if needed
-keepattributes *Annotation*
-keepclassmembers class * extends androidx.room.RoomDatabase {
    void <init>();
}
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
