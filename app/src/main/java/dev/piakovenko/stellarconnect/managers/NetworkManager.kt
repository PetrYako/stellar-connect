package dev.piakovenko.stellarconnect.managers

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Manages network connectivity state and provides reactive updates
 */
object NetworkManager {
    private const val TAG = "NetworkManager"
    
    private lateinit var connectivityManager: ConnectivityManager
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    
    // Network state
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    
    // Track when connection was restored (for ad loading retry logic)
    private val _connectionRestored = MutableStateFlow(false)
    val connectionRestored: StateFlow<Boolean> = _connectionRestored.asStateFlow()
    
    fun initialize(context: Context) {
        connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        
        // Set initial state
        _isConnected.value = isNetworkAvailable()
        
        // Register network callback
        registerNetworkCallback()
    }
    
    suspend fun initializeAsync(context: Context) = withContext(Dispatchers.Main) {
        initialize(context)
    }
    
    private fun registerNetworkCallback() {
        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .build()
        
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val wasConnected = _isConnected.value
                _isConnected.value = true
                
                // Signal connection restored if we were previously disconnected
                if (!wasConnected) {
                    _connectionRestored.value = true
                }
            }
            
            override fun onLost(network: Network) {
                _isConnected.value = isNetworkAvailable()
                _connectionRestored.value = false
            }
            
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val connected = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val wasConnected = _isConnected.value
                _isConnected.value = connected
                
                // Signal connection restored if we were previously disconnected and now have internet
                if (!wasConnected && connected) {
                    _connectionRestored.value = true
                }
            }
        }
        
        try {
            connectivityManager.registerNetworkCallback(networkRequest, networkCallback!!)
        } catch (_: Exception) {
        }
    }
    
    private fun isNetworkAvailable(): Boolean {
        return try {
            val activeNetwork = connectivityManager.activeNetwork ?: return false
            val networkCapabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
            
            networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (e: Exception) {
            false
        }
    }
    
    fun resetConnectionRestoredFlag() {
        _connectionRestored.value = false
    }
    
    fun cleanup() {
        networkCallback?.let { callback ->
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
        networkCallback = null
    }
}