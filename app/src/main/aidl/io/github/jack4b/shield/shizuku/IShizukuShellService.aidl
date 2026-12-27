package io.github.jack4b.shield.shizuku;

import android.os.ParcelFileDescriptor;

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
    /** Ustawienia samej Tarczy (nazwy z SelfSetting); pakiet jest stały, więc nie da się podać innego. */
    boolean applySelf(in String[] settings) = 8;
    /** Odczyt app-op Tarczy (numer z listy SelfSetting.READABLE_OPS). */
    String readSelfOp(int op) = 9;
    /** Instaluje nową wersję Tarczy (APK ze strumienia). installer = dotychczasowy sklep albo pusty. Zwraca odpowiedź systemu. */
    String installUpdate(in ParcelFileDescriptor apk, long size, String installer) = 10;
    void destroy() = 16777114;
}
