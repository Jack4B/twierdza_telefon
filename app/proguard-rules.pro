# Trasy nawigacji (kotlinx.serialization) — reguły dostarcza biblioteka.
# Tink (security-crypto) — brakujące opcjonalne klasy adnotacji.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Shizuku UserService (ładowane po nazwie klasy w procesie ADB/root).
-keep class io.github.jack4b.shield.data.shizuku.ShizukuShellService { *; }
-keep interface io.github.jack4b.shield.shizuku.IShizukuShellService { *; }
-keep class io.github.jack4b.shield.shizuku.IShizukuShellService$** { *; }
-keep class rikka.shizuku.** { *; }

# Tesseract (JNI sięga do klas i pól po nazwie, a biblioteka nie ma własnych reguł).
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }

# BouncyCastle PKIX (Lokalny CA 3.0.0 — opcjonalne klasy JNDI/LDAP/SunJCE nieobecne na Androidzie).
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-dontwarn java.awt.**
