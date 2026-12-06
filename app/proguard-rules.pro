# Trasy nawigacji (kotlinx.serialization) — reguły dostarcza biblioteka.
# Tink (security-crypto) — brakujące opcjonalne klasy adnotacji.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Shizuku UserService (ładowane po nazwie klasy w procesie ADB/root).
-keep class io.github.jack4b.shield.data.shizuku.ShizukuShellService { *; }
-keep interface io.github.jack4b.shield.shizuku.IShizukuShellService { *; }
-keep class io.github.jack4b.shield.shizuku.IShizukuShellService$** { *; }
-keep class rikka.shizuku.** { *; }

# BouncyCastle PKIX (Lokalny CA 3.0.0 — opcjonalne klasy JNDI/LDAP/SunJCE nieobecne na Androidzie).
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-dontwarn java.awt.**
