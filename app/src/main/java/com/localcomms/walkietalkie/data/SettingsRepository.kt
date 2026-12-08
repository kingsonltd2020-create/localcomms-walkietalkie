package com.localcomms.walkietalkie.data

import android.content.Context
import android.content.SharedPreferences
import com.localcomms.walkietalkie.model.NetworkRole
import com.localcomms.walkietalkie.model.NetworkSettings

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun loadSettings(): NetworkSettings {
        val name = prefs.getString(KEY_DISPLAY_NAME, DEFAULT_NAME)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_NAME
        val hostIp = prefs.getString(KEY_HOST_IP, DEFAULT_HOST_IP)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_HOST_IP
        val port = prefs.getInt(KEY_PORT, DEFAULT_PORT)
            .takeIf { it in 1024..65535 } ?: DEFAULT_PORT
        val roleName = prefs.getString(KEY_ROLE, NetworkRole.HOST.name) ?: NetworkRole.HOST.name
        val role = runCatching { NetworkRole.valueOf(roleName) }.getOrDefault(NetworkRole.HOST)

        return NetworkSettings(
            displayName = name,
            hostIp = hostIp,
            port = port,
            role = role
        )
    }

    fun saveSettings(settings: NetworkSettings) {
        prefs.edit()
            .putString(KEY_DISPLAY_NAME, settings.displayName.trim())
            .putString(KEY_HOST_IP, settings.hostIp.trim())
            .putInt(KEY_PORT, settings.port)
            .putString(KEY_ROLE, settings.role.name)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "localcomms_prefs"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_HOST_IP = "host_ip"
        private const val KEY_PORT = "port"
        private const val KEY_ROLE = "network_role"

        private const val DEFAULT_NAME = "Unit-01"
        private const val DEFAULT_HOST_IP = "192.168.43.1"
        const val DEFAULT_PORT = 50005
    }
}
