package dev.piakovenko.stellarconnect

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import dev.piakovenko.stellarconnect.managers.LanguageManager
import java.util.Locale

class StoriesApplication : Application() {
    
    override fun onCreate() {
        super.onCreate()
        // Initialize LanguageManager at application level
        LanguageManager.initialize(this)
    }
    
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(updateBaseContextLocale(base))
    }
    
    private fun updateBaseContextLocale(context: Context): Context {
        // Get saved language preference
        val prefs = context.getSharedPreferences("language_prefs", MODE_PRIVATE)
        val savedLanguage = prefs.getString("selected_language", null)
        
        return if (savedLanguage != null) {
            val locale = Locale(savedLanguage)
            val config = Configuration(context.resources.configuration)
            config.setLocale(locale)
            Locale.setDefault(locale)
            context.createConfigurationContext(config)
        } else {
            context
        }
    }
}