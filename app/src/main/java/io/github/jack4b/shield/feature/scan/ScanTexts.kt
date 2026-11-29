package io.github.jack4b.shield.feature.scan

import androidx.annotation.StringRes
import io.github.jack4b.shield.R
import io.github.jack4b.shield.engine.scan.ApkCapability

object ScanTexts {
    @StringRes
    fun capability(c: ApkCapability): Int = when (c) {
        ApkCapability.ACCESSIBILITY -> R.string.cap_accessibility
        ApkCapability.DEVICE_ADMIN -> R.string.cap_device_admin
        ApkCapability.NOTIFICATION_LISTENER -> R.string.cap_notification_listener
        ApkCapability.READ_SMS -> R.string.cap_read_sms
        ApkCapability.SEND_SMS -> R.string.cap_send_sms
        ApkCapability.OVERLAY -> R.string.cap_overlay
        ApkCapability.INSTALL_PACKAGES -> R.string.cap_install_packages
        ApkCapability.VPN -> R.string.cap_vpn
        ApkCapability.CALL_LOG -> R.string.cap_call_log
        ApkCapability.CALL_PHONE -> R.string.cap_call_phone
        ApkCapability.CONTACTS -> R.string.cap_contacts
        ApkCapability.MICROPHONE -> R.string.cap_microphone
        ApkCapability.CAMERA -> R.string.cap_camera
        ApkCapability.LOCATION -> R.string.cap_location
        ApkCapability.ALL_APPS -> R.string.cap_all_apps
    }

    fun size(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
