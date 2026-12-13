# Room / WorkManager / DataStore מגיעים עם כללי keep משלהם.
# שמות ה-enum נשמרים בהגדרות ובמסד הנתונים לפי השם, ולכן לא משנים אותם.
-keepclassmembers enum com.rewind.app.** { *; }
# Workers נוצרים ע"י WorkManager בשיקוף (reflection).
-keep class com.rewind.app.workers.** { *; }
