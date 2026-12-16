package com.tako.app

import android.app.Application
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings

class TakoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Firebase Remote Config is only for non-sensitive presentation/availability flags.
        // Every value has a safe local fallback; Tako's API remains authoritative for access/data.
        FirebaseRemoteConfig.getInstance().apply {
            setConfigSettingsAsync(remoteConfigSettings {
                minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 0 else 3_600
            })
            setDefaultsAsync(mapOf(
                "maintenance_mode" to false,
                "maintenance_message" to "",
                "minimum_version_code" to 1L,
                "show_update_prompt" to false
            )).addOnSuccessListener { fetchAndActivate() }
        }
    }
}
