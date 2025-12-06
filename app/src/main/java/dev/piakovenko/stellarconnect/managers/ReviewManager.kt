package dev.piakovenko.stellarconnect.managers

import android.app.Activity
import android.content.Context
import com.google.android.play.core.review.ReviewInfo
import com.google.android.play.core.review.ReviewManager
import com.google.android.play.core.review.ReviewManagerFactory
import androidx.core.content.edit
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ReviewManager {
    private const val TAG = "ReviewManager"
    private const val PREFS_NAME = "stellar_connect_prefs"
    private const val KEY_PUZZLES_COMPLETED = "puzzles_completed"
    private const val KEY_REVIEW_SHOWN = "review_shown"
    private const val KEY_LAST_REVIEW_REQUEST = "last_review_request"
    
    private const val MIN_PUZZLES_FOR_REVIEW = 5
    private const val DAYS_BETWEEN_REVIEWS = 30
    
    private lateinit var reviewManager: ReviewManager

    suspend fun initializeAsync(context: Context) = withContext(Dispatchers.Main) {
        reviewManager = ReviewManagerFactory.create(context)
    }
    
    suspend fun checkAndRequestReview(activity: Activity) {
        try {
            val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val puzzlesCompleted = prefs.getInt(KEY_PUZZLES_COMPLETED, 0)
            val reviewShown = prefs.getBoolean(KEY_REVIEW_SHOWN, false)
            val lastReviewRequest = prefs.getLong(KEY_LAST_REVIEW_REQUEST, 0)
            
            val currentTime = System.currentTimeMillis()
            val daysSinceLastRequest = (currentTime - lastReviewRequest) / (1000 * 60 * 60 * 24)
            
            if (puzzlesCompleted >= MIN_PUZZLES_FOR_REVIEW && 
                (!reviewShown || daysSinceLastRequest >= DAYS_BETWEEN_REVIEWS)) {
                
                val reviewInfo = requestReviewFlow()
                if (reviewInfo != null) {
                    launchReviewFlow(activity, reviewInfo)
                    
                    prefs.edit {
                        putBoolean(KEY_REVIEW_SHOWN, true)
                        putLong(KEY_LAST_REVIEW_REQUEST, currentTime)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }
    
    private suspend fun requestReviewFlow(): ReviewInfo? {
        return try {
            val request = reviewManager.requestReviewFlow()
            request.await()
        } catch (_: Exception) {
            null
        }
    }
    
    private suspend fun launchReviewFlow(activity: Activity, reviewInfo: ReviewInfo) {
        try {
            val flow = reviewManager.launchReviewFlow(activity, reviewInfo)
            flow.await()
        } catch (_: Exception) {
        }
    }
    
    fun incrementPuzzlesCompleted(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getInt(KEY_PUZZLES_COMPLETED, 0)
        prefs.edit { putInt(KEY_PUZZLES_COMPLETED, current + 1) }
    }

}