# R8-Regeln für den Release-Build.
# kotlinx.serialization und Media3 bringen eigene Regeln mit; hier nur die Feed-/Update-Klassen absichern.
-keep,includedescriptorclasses class de.enigmawelt.tv.**$$serializer { *; }
-keepclassmembers class de.enigmawelt.tv.** {
    *** Companion;
}
-keepclasseswithmembers class de.enigmawelt.tv.** {
    kotlinx.serialization.KSerializer serializer(...);
}
