-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class app.coffeecalc.**$$serializer { *; }
-keepclassmembers class app.coffeecalc.** { *** Companion; }
# WorkManager (pulled in by Glance) instantiates its Room database (WorkDatabase_Impl) by reflection.
# Without this, R8 strips the generated class and release builds crash at startup in InitializationProvider.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
