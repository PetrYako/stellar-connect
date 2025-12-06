package dev.piakovenko.stellarconnect.managers

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object AdManager {
    private const val TAG = "AdManager"


    //    // Ad unit test ID for rewarded ads
    private const val REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

    //
//    // Ad unit test ID for interstitial ads
    private const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

    private var rewardedAd: RewardedAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var isLoadingAd = false
    private var isLoadingInterstitial = false

    // Track ad availability
    private val _isAdReady = MutableStateFlow(false)
    val isAdReady: StateFlow<Boolean> = _isAdReady.asStateFlow()

    private val _isInterstitialReady = MutableStateFlow(false)
    val isInterstitialReady: StateFlow<Boolean> = _isInterstitialReady.asStateFlow()

    // Track if ads were previously working (for language change persistence)
    private val _wasAdsPreviouslyWorking = MutableStateFlow(false)
    val wasAdsPreviouslyWorking: StateFlow<Boolean> = _wasAdsPreviouslyWorking.asStateFlow()

    // Network monitoring and retry logic
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var networkMonitoringJob: Job? = null
    private var retryJob: Job? = null
    private var lastRetryAttempt = 0L
    private const val RETRY_DELAY_MS = 30000L // 30 seconds between retry attempts

    private lateinit var appContext: Context

    // Initialize AdMob SDK
    fun initialize(context: Context) {
        appContext = context.applicationContext

        // Configure ads for child-directed treatment, UAC in EEA, and G rating
        val cfg = RequestConfiguration.Builder()
            .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE)
            .setTagForUnderAgeOfConsent(RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_TRUE)
            .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G)
            .build()
        MobileAds.setRequestConfiguration(cfg)

        MobileAds.initialize(context) { initializationStatus ->
            initializationStatus.adapterStatusMap.forEach { (adapter, status) ->
            }
            loadRewardedAd(context)
            loadInterstitialAd(context)

            // Start monitoring network state for auto-retry
            startNetworkMonitoring()
        }
    }

    private fun startNetworkMonitoring() {
        // Cancel any existing monitoring
        networkMonitoringJob?.cancel()

        networkMonitoringJob = scope.launch {
            NetworkManager.connectionRestored.collect { connectionRestored ->
                if (connectionRestored && !isLoadingAd) {

                    // Debounce retry attempts
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastRetryAttempt >= RETRY_DELAY_MS) {
                        lastRetryAttempt = currentTime

                        if (!_isAdReady.value) {
                            loadRewardedAd(appContext)
                        }

                        if (!_isInterstitialReady.value && !isLoadingInterstitial) {
                            loadInterstitialAd(appContext)
                        }

                        NetworkManager.resetConnectionRestoredFlag()
                    }
                }
            }
        }
    }

    // Load a rewarded ad
    fun loadRewardedAd(context: Context) {
        if (isLoadingAd || rewardedAd != null) {
            return
        }

        // Check network connectivity before attempting to load
        if (!NetworkManager.isConnected.value) {
            return
        }

        isLoadingAd = true
        _isAdReady.value = false

        val adRequest = AdRequest.Builder().build()

        RewardedAd.load(
            context,
            REWARDED_AD_UNIT_ID,
            adRequest,
            object : RewardedAdLoadCallback() {
                override fun onAdFailedToLoad(adError: LoadAdError) {
                    rewardedAd = null
                    isLoadingAd = false
                    _isAdReady.value = false
                }

                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    isLoadingAd = false
                    _isAdReady.value = true
                    _wasAdsPreviouslyWorking.value = true // Remember that ads work

                    // Set the FullScreenContentCallback
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {

                        override fun onAdDismissedFullScreenContent() {
                            rewardedAd = null
                            _isAdReady.value = false
                            // Load a new ad for next time
                            loadRewardedAd(context)
                        }

                        override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                            rewardedAd = null
                            _isAdReady.value = false
                        }

                        override fun onAdImpression() {
                            // Mark that a rewarded ad unit was seen
                            try {
                                ProgressManager.markRewardedAdWatched()
                                ProgressManager.markRewardedAdWatchedInCurrentBlock()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            }
        )
    }

    // Load an interstitial ad
    fun loadInterstitialAd(context: Context) {
        if (isLoadingInterstitial || interstitialAd != null) {
            return
        }

        // Check network connectivity before attempting to load
        if (!NetworkManager.isConnected.value) {
            return
        }

        isLoadingInterstitial = true
        _isInterstitialReady.value = false

        val adRequest = AdRequest.Builder().build()

        InterstitialAd.load(
            context,
            INTERSTITIAL_AD_UNIT_ID,
            adRequest,
            object : InterstitialAdLoadCallback() {
                override fun onAdFailedToLoad(adError: LoadAdError) {
                    interstitialAd = null
                    isLoadingInterstitial = false
                    _isInterstitialReady.value = false
                }

                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    isLoadingInterstitial = false
                    _isInterstitialReady.value = true
                    _wasAdsPreviouslyWorking.value = true

                    // Set the FullScreenContentCallback
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {

                        override fun onAdDismissedFullScreenContent() {
                            interstitialAd = null
                            _isInterstitialReady.value = false
                            // Load a new ad for next time
                            loadInterstitialAd(context)
                        }

                        override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                            interstitialAd = null
                            _isInterstitialReady.value = false
                        }
                    }
                }
            }
        )
    }

    // Show rewarded ad for heart restoration
    fun showRewardedAdForHeart(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onAdFailed: () -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            onAdFailed()
            return
        }

        ad.show(activity) { rewardItem ->
            onRewardEarned()
        }
    }

    // Show rewarded ad for hint restoration
    fun showRewardedAdForHint(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onAdFailed: () -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            onAdFailed()
            return
        }

        ad.show(activity) { rewardItem ->
            onRewardEarned()
        }
    }

    // Show interstitial ad for milestone achievements
    fun showInterstitialAd(
        activity: Activity,
        onAdDismissed: () -> Unit = {}
    ) {
        val ad = interstitialAd
        if (ad == null) {
            onAdDismissed()
            return
        }

        // Override the callback to include our custom onAdDismissed
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {

            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                _isInterstitialReady.value = false
                onAdDismissed()
                // Load a new ad for next time
                loadInterstitialAd(activity)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
                _isInterstitialReady.value = false
                onAdDismissed()
            }

            override fun onAdImpression() {
                // Record that the user has seen an ad at least once
                try {
                    ProgressManager.markAdWatched()
                } catch (_: Exception) {
                }
            }
        }

        ad.show(activity)
    }

    fun cleanup() {
        networkMonitoringJob?.cancel()
        retryJob?.cancel()
        rewardedAd = null
        interstitialAd = null
        _isAdReady.value = false
        _isInterstitialReady.value = false
        isLoadingAd = false
        isLoadingInterstitial = false
    }

}
