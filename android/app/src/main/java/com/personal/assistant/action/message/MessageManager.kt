package com.personal.assistant.action.message

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "MessageManager"

interface MessageManager {
    fun sendWhatsAppMessage(phoneNumber: String, messageText: String): Result<String>
    fun sendSmsMessage(phoneNumber: String, messageText: String): Result<String>
}

@Singleton
class MessageManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : MessageManager {

    override fun sendWhatsAppMessage(phoneNumber: String, messageText: String): Result<String> {
        return try {
            val cleanPhone = phoneNumber.replace(Regex("[^0-9+]"), "").trim()
            val encodedText = URLEncoder.encode(messageText, StandardCharsets.UTF_8.name())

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
            val canHandle = intent.resolveActivity(packageManager) != null

            if (canHandle) {
                context.startActivity(intent)
                Log.d(TAG, "Launched WhatsApp with message: \"${messageText.take(30)}\"")
                Result.success("Opening WhatsApp for $phoneNumber: \"$messageText\"")
            } else {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(fallbackIntent)
                Result.success("Opening WhatsApp for $phoneNumber: \"$messageText\"")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch WhatsApp", e)
            Result.failure(e)
        }
    }

    override fun sendSmsMessage(phoneNumber: String, messageText: String): Result<String> {
        return try {
            val cleanPhone = phoneNumber.replace(Regex("[^0-9+]"), "").trim()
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
            Log.d(TAG, "Launched SMS composer with message: \"${messageText.take(30)}\"")
            Result.success("Opening SMS composer for $phoneNumber: \"$messageText\"")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch SMS composer", e)
            Result.failure(e)
        }
    }
}
