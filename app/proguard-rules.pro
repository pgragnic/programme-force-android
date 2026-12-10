# Règles R8 d'UpRep (paquet de publication).
# Le code de l'appli est gardé tel quel (petit, et lu en partie par réflexion : JSON, Supabase, récepteurs, services) ;
# seul le code inutilisé des bibliothèques est retiré. Les bibliothèques (Compose, kotlinx.serialization, Supabase, Ktor,
# coroutines) apportent leurs propres règles.
-keep class fr.pgragnic.force.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization : sérialiseurs générés
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static ** Companion;
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Connexion Google (Credential Manager, documentation Android)
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Ktor / Supabase : classes facultatives absentes sur Android
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn io.ktor.util.debug.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
