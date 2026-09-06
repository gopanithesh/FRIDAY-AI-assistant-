package com.personal.assistant.action.message

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "MessageManager"

interface MessageManager {
    fun isWhatsAppInstalled(): Boolean
    fun isSmsAvailable(): Boolean
    fun sendWhatsAppMessage(phoneNumber: String, messageText: String, recipientName: String? = null): Result<String>
    fun sendSmsMessage(phoneNumber: String, messageText: String, recipientName: String? = null): Result<String>
}

@Singleton
class MessageManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : MessageManager {

    override fun isWhatsAppInstalled(): Boolean {
        val pm = context.packageManager
        return try {
            pm.getPackageInfo("com.whatsapp", PackageManager.GET_ACTIVITIES)
            true
        } catch (e: Exception) {
            try {
                pm.getPackageInfo("com.whatsapp.w4b", PackageManager.GET_ACTIVITIES)
                true
            } catch (ex: Exception) {
                false
            }
        }
    }

    override fun isSmsAvailable(): Boolean {
        val testIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
        return testIntent.resolveActivity(context.packageManager) != null
    }

    override fun sendWhatsAppMessage(
        phoneNumber: String,
        messageText: String,
        recipientName: String?
    ): Result<String> {
        return try {
            val cleanPhone = phoneNumber.replace(Regex("[^0-9+]"), "").trim()
            val displayName = recipientName ?: if (cleanPhone.isNotBlank()) cleanPhone else "recipient"

            if (!isWhatsAppInstalled()) {
                Log.w(TAG, "[WHATSAPP_DEBUG] WhatsApp application is not installed on this device.")
                return Result.failure(
                    IllegalStateException("WhatsApp is not installed on this device. Please install WhatsApp to send messages.")
                )
            }

            // Uri.encode handles emojis, non-ASCII (Hindi/Unicode/₹), spaces (%20), '&', '?', '#', '%' correctly
            val encodedText = Uri.encode(messageText)

            val uri = if (cleanPhone.isNotBlank()) {
                val digitsOnly = if (cleanPhone.startsWith("+")) cleanPhone.substring(1) else cleanPhone
                Uri.parse("https://api.whatsapp.com/send?phone=$digitsOnly&text=$encodedText")
            } else {
                Uri.parse("https://api.whatsapp.com/send?text=$encodedText")
            }

            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                setPackage("com.whatsapp")
            }

            val packageManager = context.packageManager
            if (intent.resolveActivity(packageManager) == null) {
                intent.setPackage("com.whatsapp.w4b")
                if (intent.resolveActivity(packageManager) == null) {
                    intent.setPackage(null)
                }
            }

            context.startActivity(intent)
            Log.d(TAG, "[WHATSAPP_DEBUG] Successfully opened WhatsApp chat for '$displayName'")
            Result.success("Opened WhatsApp chat for '$displayName' with your pre-filled message. (Tap Send in WhatsApp to deliver)")
        } catch (e: Exception) {
            Log.e(TAG, "[WHATSAPP_DEBUG] Failed to launch WhatsApp", e)
            Result.failure(e)
        }
    }

    override fun sendSmsMessage(
        phoneNumber: String,
        messageText: String,
        recipientName: String?
    ): Result<String> {
        return try {
            val cleanPhone = phoneNumber.replace(Regex("[^0-9+]"), "").trim()
            val displayName = recipientName ?: if (cleanPhone.isNotBlank()) cleanPhone else "recipient"

            if (!isSmsAvailable()) {
                Log.w(TAG, "[SMS_DEBUG] No SMS application found on this device.")
                return Result.failure(
                    IllegalStateException("No SMS messaging application is available on this device.")
                )
            }

            val uri = if (cleanPhone.isNotBlank()) {
                Uri.parse("smsto:$cleanPhone")
            } else {
                Uri.parse("smsto:")
            }

            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", messageText)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }

            context.startActivity(intent)
            Log.d(TAG, "[SMS_DEBUG] Successfully opened SMS composer for '$displayName'")
            Result.success("Opened SMS composer for '$displayName' with your pre-filled text. (Tap Send in SMS app to deliver)")
        } catch (e: Exception) {
            Log.e(TAG, "[SMS_DEBUG] Failed to launch SMS composer", e)
            Result.failure(e)
        }
    }
}
