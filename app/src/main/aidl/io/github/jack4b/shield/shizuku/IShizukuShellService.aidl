package io.github.jack4b.shield.shizuku;

/**
 * Ograniczony interfejs AIDL dla procesu Shizuku UserService (ADB shell UID 2000 lub root UID 0).
 * Celowo nie udostępnia dowolnego wykonywania poleceń shell — wyłącznie konkretne, bezpieczne akcje obronne
 * z walidacją nazwy pakietu (AppOps, force-stop, suspend).
 */
interface IShizukuShellService {
    int getUid() = 1;
    boolean setBackgroundRestricted(String packageName, boolean restricted) = 2;
    boolean setClipboardBlocked(String packageName, boolean blocked) = 3;
    boolean setOverlayBlocked(String packageName, boolean blocked) = 4;
    boolean forceStopPackage(String packageName) = 5;
    boolean setSuspended(String packageName, boolean suspended) = 6;
    String getAppOpsSummary(String packageName) = 7;
    void destroy() = 16777114;
}
