package dev.piakovenko.stellarconnect.managers

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Handles asynchronous initialization of all app managers
 */
object ManagerInitializer {
    private const val TAG = "ManagerInitializer"
    
    data class InitializationState(
        val isInitializing: Boolean = false,
        val isInitialized: Boolean = false,
        val criticalManagersReady: Boolean = false,
        val progress: Float = 0f,
        val error: String? = null
    )
    
    private val _initializationState = MutableStateFlow(InitializationState())
    val initializationState: StateFlow<InitializationState> = _initializationState.asStateFlow()
    
    /**
     * Initialize all managers asynchronously
     * Critical managers are initialized first and in parallel where possible
     */
    suspend fun initializeManagers(context: Context) = coroutineScope {
        if (_initializationState.value.isInitialized || _initializationState.value.isInitializing) {
            return@coroutineScope
        }
        
        _initializationState.value = InitializationState(isInitializing = true)
        
        try {
            // Phase 1: Initialize critical managers in parallel
            // These are needed before showing any UI
            val criticalJobs = listOf(
                async {
                    GameStateManager.initializeAsync(context)
                    updateProgress(0.2f)
                },
                async {
                    ProgressManager.initializeAsync(context)
                    updateProgress(0.3f)
                },
                async {
                    NetworkManager.initializeAsync(context)
                    updateProgress(0.35f)
                },
                async {
                    try {
                        withContext(Dispatchers.Main) {
                            AdManager.initialize(context)
                        }
                        updateProgress(0.4f)
                    } catch (e: Exception) {
                        // Don't fail the whole initialization if ads fail
                        updateProgress(0.4f)
                    }
                }
            )
            
            // Wait for critical managers
            criticalJobs.awaitAll()
            
            _initializationState.value = _initializationState.value.copy(
                criticalManagersReady = true,
                progress = 0.4f
            )
            
            // Phase 2: Initialize non-critical managers in parallel
            // These can initialize while the UI is already showing
            val nonCriticalJobs = listOf(
                async {
                    SoundManager.initializeAsync(context)
                    updateProgress(0.7f)
                },
                async {
                    ReviewManager.initializeAsync(context)
                    updateProgress(1.0f)
                }
            )
            
            // Wait for non-critical managers
            nonCriticalJobs.awaitAll()
            
            _initializationState.value = InitializationState(
                isInitializing = false,
                isInitialized = true,
                criticalManagersReady = true,
                progress = 1.0f
            )
            
        } catch (e: Exception) {
            _initializationState.value = InitializationState(
                isInitializing = false,
                isInitialized = false,
                criticalManagersReady = false,
                error = e.message
            )
            throw e
        }
    }
    
    /**
     * Reset initialization state (useful for testing)
     */
    fun reset() {
        _initializationState.value = InitializationState()
    }
    
    private fun updateProgress(newProgress: Float) {
        _initializationState.value = _initializationState.value.copy(
            progress = maxOf(_initializationState.value.progress, newProgress)
        )
    }
}