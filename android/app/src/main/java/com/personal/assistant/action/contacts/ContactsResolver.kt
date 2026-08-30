package com.personal.assistant.action.contacts

import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ContactsResolver"

data class ContactCandidate(
    val id: String,
    val name: String,
    val phone: String?,
    val email: String?
)

sealed class ContactResolutionResult {
    data class SingleMatch(val contact: ContactCandidate) : ContactResolutionResult()
    data class MultipleMatches(val query: String, val candidates: List<ContactCandidate>) : ContactResolutionResult()
    data class NoMatch(val query: String) : ContactResolutionResult()
    data class PermissionRequired(val message: String) : ContactResolutionResult()
}

interface ContactsResolver {
    fun hasContactsPermission(): Boolean
    fun resolveContact(query: String): ContactResolutionResult
}

/**
 * ContactsResolverImpl handles comprehensive contact lookups across OnePlus OxygenOS, Google Contacts, SIM card, and device phonebook.
 */
@Singleton
class ContactsResolverImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : ContactsResolver {

    override fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun resolveContact(query: String): ContactResolutionResult {
        val trimmed = query.trim()
        Log.d(TAG, "[CONTACTS_DEBUG] NATIVE API CALLED: ContactsResolver.resolveContact('$trimmed')")

        if (trimmed.isBlank()) {
            return ContactResolutionResult.NoMatch(query)
        }

        // If query is already a phone number
        val numericOnly = trimmed.replace(" ", "").replace("-", "")
        if (numericOnly.matches(Regex("^\\+?\\d{3,}$"))) {
            Log.d(TAG, "[CONTACTS_DEBUG] Query is a direct phone number: $trimmed")
            return ContactResolutionResult.SingleMatch(
                ContactCandidate(
                    id = "direct_num",
                    name = trimmed,
                    phone = trimmed,
                    email = null
                )
            )
        }

        if (!hasContactsPermission()) {
            Log.w(TAG, "[CONTACTS_DEBUG] READ_CONTACTS permission missing.")
            return ContactResolutionResult.PermissionRequired(
                "Contacts access (READ_CONTACTS) is required to look up contacts."
            )
        }

        val candidatesMap = mutableMapOf<String, ContactCandidate>()

        // 1. Primary Search via Phone CONTENT_FILTER_URI (Fastest, indexed, case-insensitive, handles Google Sync)
        val filterUri = Uri.withAppendedPath(
            ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
            Uri.encode(trimmed)
        )
        val phoneProjection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        var filterCursor: Cursor? = null
        try {
            filterCursor = context.contentResolver.query(
                filterUri,
                phoneProjection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )

            if (filterCursor != null) {
                val idIdx = filterCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = filterCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIdx = filterCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (filterCursor.moveToNext()) {
                    val id = if (idIdx >= 0) filterCursor.getString(idIdx) else ""
                    val name = if (nameIdx >= 0) filterCursor.getString(nameIdx) ?: trimmed else trimmed
                    val phone = if (numberIdx >= 0) filterCursor.getString(numberIdx) else null

                    if (id.isNotBlank() && !phone.isNullOrBlank()) {
                        val existing = candidatesMap[id]
                        candidatesMap[id] = ContactCandidate(
                            id = id,
                            name = name,
                            phone = phone,
                            email = existing?.email
                        )
                        Log.d(TAG, "[CONTACTS_DEBUG] Match found via filterUri: ID=$id, Name='$name', Phone='$phone'")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "[CONTACTS_DEBUG] Error querying phone filterUri: ${e.message}")
        } finally {
            filterCursor?.close()
        }

        // 2. Broad Search via Phone CONTENT_URI with COLLATE NOCASE
        if (candidatesMap.isEmpty()) {
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? COLLATE NOCASE OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
            val selectionArgs = arrayOf("%$trimmed%", "%$trimmed%")

            var broadCursor: Cursor? = null
            try {
                broadCursor = context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    phoneProjection,
                    selection,
                    selectionArgs,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                )

                if (broadCursor != null) {
                    val idIdx = broadCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val nameIdx = broadCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numberIdx = broadCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                    while (broadCursor.moveToNext()) {
                        val id = if (idIdx >= 0) broadCursor.getString(idIdx) else ""
                        val name = if (nameIdx >= 0) broadCursor.getString(nameIdx) ?: trimmed else trimmed
                        val phone = if (numberIdx >= 0) broadCursor.getString(numberIdx) else null

                        if (id.isNotBlank() && !phone.isNullOrBlank()) {
                            candidatesMap[id] = ContactCandidate(
                                id = id,
                                name = name,
                                phone = phone,
                                email = null
                            )
                            Log.d(TAG, "[CONTACTS_DEBUG] Match found via broad LIKE query: ID=$id, Name='$name', Phone='$phone'")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "[CONTACTS_DEBUG] Error querying broad phone LIKE: ${e.message}")
            } finally {
                broadCursor?.close()
            }
        }

        // 3. Fallback: Search all contacts and match display name case-insensitively
        if (candidatesMap.isEmpty()) {
            var allCursor: Cursor? = null
            try {
                allCursor = context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    phoneProjection,
                    null,
                    null,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                )
                if (allCursor != null) {
                    val idIdx = allCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val nameIdx = allCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numberIdx = allCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                    val cleanQuery = trimmed.lowercase().replace(" ", "")
                    while (allCursor.moveToNext()) {
                        val id = if (idIdx >= 0) allCursor.getString(idIdx) else ""
                        val name = if (nameIdx >= 0) allCursor.getString(nameIdx) ?: "" else ""
                        val phone = if (numberIdx >= 0) allCursor.getString(numberIdx) else null

                        val cleanName = name.lowercase().replace(" ", "")
                        if (cleanName.contains(cleanQuery) || cleanQuery.contains(cleanName)) {
                            if (id.isNotBlank() && !phone.isNullOrBlank()) {
                                candidatesMap[id] = ContactCandidate(id, name, phone, null)
                                Log.d(TAG, "[CONTACTS_DEBUG] Match found via in-memory comparison: Name='$name', Phone=****${phone.takeLast(4)}")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "[CONTACTS_DEBUG] Error querying fallback contacts: ${e.message}")
            } finally {
                allCursor?.close()
            }
        }

        val candidates = candidatesMap.values.toList()
        Log.d(TAG, "[CONTACTS_DEBUG] NATIVE RESULT: Found ${candidates.size} candidate(s)")

        return when {
            candidates.isEmpty() -> ContactResolutionResult.NoMatch(trimmed)
            candidates.size == 1 -> ContactResolutionResult.SingleMatch(candidates.first())
            else -> ContactResolutionResult.MultipleMatches(trimmed, candidates)
        }
    }
}
