package dev.piakovenko.stellarconnect.managers

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import androidx.core.content.edit
import android.app.Activity

object LanguageManager {
    private const val PREFS_NAME = "language_prefs"
    private const val KEY_SELECTED_LANGUAGE = "selected_language"
    
    private val _currentLanguage = MutableStateFlow("en")
    val currentLanguage: StateFlow<String> = _currentLanguage.asStateFlow()
    
    private val supportedLanguages = mapOf(
        "en" to LanguageInfo("English", "🇺🇸"),
        "es" to LanguageInfo("Español", "🇪🇸"), 
        "fr" to LanguageInfo("Français", "🇫🇷"),
        "de" to LanguageInfo("Deutsch", "🇩🇪"),
        "hi" to LanguageInfo("हिन्दी", "🇮🇳"),
        "ru" to LanguageInfo("Русский", "🇷🇺"),
        "ja" to LanguageInfo("日本語", "🇯🇵"),
        "ko" to LanguageInfo("한국어", "🇰🇷"),
        "zh" to LanguageInfo("简体中文", "🇨🇳")
    )
    
    data class LanguageInfo(
        val name: String,
        val flag: String
    )
    
    fun initialize(context: Context) {
        val prefs = getPreferences(context)
        val savedLanguage = prefs.getString(KEY_SELECTED_LANGUAGE, null)
        
        if (savedLanguage != null && supportedLanguages.containsKey(savedLanguage)) {
            _currentLanguage.value = savedLanguage
            
            // Always apply the language to ensure it's set correctly
            applyLanguage(savedLanguage)
            if (context is Activity) {
                updateActivityLocale(context, savedLanguage)
            }
        } else {
            // Use system default language if supported, otherwise fallback to English
            val systemLanguage = Locale.getDefault().language
            val languageToUse = if (supportedLanguages.containsKey(systemLanguage)) {
                systemLanguage
            } else {
                "en"
            }
            _currentLanguage.value = languageToUse
            applyLanguage(languageToUse)
            if (context is Activity) {
                updateActivityLocale(context, languageToUse)
            }
        }
    }
    
    fun setLanguage(context: Context, languageCode: String) {
        if (supportedLanguages.containsKey(languageCode) && languageCode != _currentLanguage.value) {
            // Save preference first
            saveLanguagePreference(context, languageCode)
            
            // Update state
            _currentLanguage.value = languageCode
            
            // Apply language change
            applyLanguage(languageCode)

            //Rest manager initialization state before recreation
            ManagerInitializer.reset()

            // Force restart the app to apply the language change
            restartApp(context)
        }
    }
    
    private fun restartApp(context: Context) {
        if (context is Activity) {
            // Simple activity recreation should work with AppCompatDelegate
            context.recreate()
        }
    }
    
    fun getSupportedLanguages(): Map<String, LanguageInfo> = supportedLanguages
    
    fun getCurrentLanguageInfo(): LanguageInfo {
        return supportedLanguages[_currentLanguage.value] ?: LanguageInfo("English", "🇺🇸")
    }
    
    private fun applyLanguage(languageCode: String) {
        try {
            // Set the default locale for the process first
            val locale = Locale(languageCode)
            Locale.setDefault(locale)
            
            // Then set AppCompat locales
            val localeList = LocaleListCompat.forLanguageTags(languageCode)
            AppCompatDelegate.setApplicationLocales(localeList)
        } catch (_: Exception) {
        }
    }
    
    fun updateActivityLocale(activity: Activity, languageCode: String) {
        try {
            val locale = Locale(languageCode)
            val config = Configuration(activity.resources.configuration)
            config.setLocale(locale)
            
            // Update the activity's resources configuration
            activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
        } catch (_: Exception) {
        }
    }
    
    private fun saveLanguagePreference(context: Context, languageCode: String) {
        getPreferences(context).edit {
            putString(KEY_SELECTED_LANGUAGE, languageCode)
        }
    }
    
    private fun getPreferences(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
}