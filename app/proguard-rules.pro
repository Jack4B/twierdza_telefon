# Trasy nawigacji (kotlinx.serialization) — reguły dostarcza biblioteka.
# Tink (security-crypto) — brakujące opcjonalne klasy adnotacji.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Shizuku UserService (ładowane po nazwie klasy w procesie ADB/root).
-keep class io.github.jack4b.shield.data.shizuku.ShizukuShellService { *; }
-keep interface io.github.jack4b.shield.shizuku.IShizukuShellService { *; }
-keep class io.github.jack4b.shield.shizuku.IShizukuShellService$** { *; }
-keep class rikka.shizuku.** { *; }
