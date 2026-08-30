package com.personal.assistant.action.call

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "PhoneCallManager"

interface PhoneCallManager {
    fun hasCallPermission(): Boolean
    fun makeCall(phoneNumber: String): Result<String>
    fun maskPhoneNumber(phoneNumber: String): String
}

/**
 * PhoneCallManager initiates permission-guarded phone calls on Android.
 *
 * Direct Calling:
 * 1. Checks CALL_PHONE permission -> uses ACTION_CALL to immediately place the call.
 * 2. Falls back to ACTION_DIAL if CALL_PHONE is not yet granted by user.
 * 3. Never crashes or drops a call request.
 */
@Singleton
class PhoneCallManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : PhoneCallManager {

    override fun hasCallPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun makeCall(phoneNumber: String): Result<String> {
        val cleanNumber = phoneNumber.trim().replace(" ", "").replace("-", "")
        Log.d(TAG, "[CALL_DEBUG] NATIVE API CALLED: PhoneCallManager.makeCall (masked: ${maskPhoneNumber(cleanNumber)})")

        if (cleanNumber.isBlank()) {
            return Result.failure(IllegalArgumentException("Phone number cannot be blank."))
        }

        val hasPermission = hasCallPermission()
        val intentAction = if (hasPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val callIntent = Intent(intentAction).apply {
            data = Uri.parse("tel:$cleanNumber")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(callIntent)
            val masked = maskPhoneNumber(cleanNumber)
            Log.d(TAG, "[CALL_DEBUG] NATIVE RESULT: Call initiated to $masked with action=$intentAction")
            Result.success("Calling $masked...")
        } catch (e: Exception) {
            Log.e(TAG, "[CALL_DEBUG] NATIVE RESULT: Exception in makeCall for $cleanNumber", e)
            // Fallback to ACTION_DIAL if ACTION_CALL failed
            try {
                val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                    data = Uri.parse("tel:$cleanNumber")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                val masked = maskPhoneNumber(cleanNumber)
                Result.success("Opening dialer for $masked...")
            } catch (dialEx: Exception) {
                Result.failure(e)
            }
        }
    }

    override fun maskPhoneNumber(phoneNumber: String): String {
        val clean = phoneNumber.trim().replace(" ", "").replace("-", "")
        if (clean.isBlank()) return "****"
        if (clean.length <= 4) {
            return "***${clean.last()}"
        }
        val last4 = clean.takeLast(4)
        return "****$last4"
    }
}
