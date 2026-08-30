package com.personal.assistant.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat

// ============================================================
// Permission definitions
// ============================================================

enum class AppPermission(
    val manifestPermission: String,
    val title: String,
    val rationale: String,
    val permanentDenialMessage: String,
    val icon: ImageVector? = null
) {
    MICROPHONE(
        manifestPermission = Manifest.permission.RECORD_AUDIO,
        title = "Microphone Access",
        rationale = "The voice assistant needs microphone access to listen to your speech and convert it to text. Without this, voice input will be unavailable.",
        permanentDenialMessage = "Microphone permission was permanently denied. To use voice input, please enable it in Settings → Apps → Personal AI Assistant → Permissions.",
        icon = null // assigned at usage sites
    ),
    NOTIFICATIONS(
        manifestPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            Manifest.permission.POST_NOTIFICATIONS
        else
            Manifest.permission.RECEIVE_BOOT_COMPLETED, // already granted at install on < API 33
        title = "Notification Permission",
        rationale = "Notifications are needed to alert you about reminders, scheduled tasks, and important events. You can customise notification categories in Settings.",
        permanentDenialMessage = "Notification permission was permanently denied. Enable it in Settings → Apps → Personal AI Assistant → Notifications."
    ),
    READ_CALENDAR(
        manifestPermission = Manifest.permission.READ_CALENDAR,
        title = "Calendar Read Access",
        rationale = "Calendar access lets the assistant read your existing events so it can avoid scheduling conflicts and remind you about upcoming commitments.",
        permanentDenialMessage = "Calendar read permission was permanently denied. Enable it in Settings → Apps → Personal AI Assistant → Permissions."
    ),
    WRITE_CALENDAR(
        manifestPermission = Manifest.permission.WRITE_CALENDAR,
        title = "Calendar Write Access",
        rationale = "Calendar write access lets the assistant create events and reminders directly in your calendar when you confirm an action.",
        permanentDenialMessage = "Calendar write permission was permanently denied. Enable it in Settings → Apps → Personal AI Assistant → Permissions."
    ),
    READ_CONTACTS(
        manifestPermission = Manifest.permission.READ_CONTACTS,
        title = "Contacts Access",
        rationale = "Contacts access lets the assistant look up people when you ask it to schedule meetings, make calls, or send messages.",
        permanentDenialMessage = "Contacts permission was permanently denied. Enable it in Settings → Apps → Personal AI Assistant → Permissions."
    )
}

// ============================================================
// Permission state
// ============================================================

sealed class PermissionState {
    object Granted : PermissionState()
    object Denied : PermissionState()
    object PermanentlyDenied : PermissionState()
    object NotRequested : PermissionState()
}

// ============================================================
// Utility
// ============================================================

fun Context.isPermissionGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

fun Context.openAppSettings() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    startActivity(intent)
}

// ============================================================
// Reusable composable: PermissionGate
// ============================================================

@Composable
fun PermissionGate(
    permission: AppPermission,
    onPermissionDenied: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var permissionState by remember {
        mutableStateOf(
            if (context.isPermissionGranted(permission.manifestPermission))
                PermissionState.Granted
            else
                PermissionState.NotRequested
        )
    }
    var showRationale by remember { mutableStateOf(false) }
    var showPermanentDenial by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionState = if (granted) {
            PermissionState.Granted
        } else {
            val permanentlyDenied = isPermanentlyDenied(context, permission.manifestPermission)
            if (permanentlyDenied) {
                showPermanentDenial = true
                PermissionState.PermanentlyDenied
            } else {
                PermissionState.Denied
            }
        }
        if (!granted) {
            onPermissionDenied?.invoke()
        }
    }

    when (permissionState) {
        is PermissionState.Granted -> content()

        is PermissionState.NotRequested, is PermissionState.Denied -> {
            LaunchedEffect(Unit) {
                showRationale = true
            }
        }

        is PermissionState.PermanentlyDenied -> {
        }
    }

    if (showRationale) {
        PermissionRationaleDialog(
            permission = permission,
            onAllow = {
                showRationale = false
                launcher.launch(permission.manifestPermission)
            },
            onDeny = {
                showRationale = false
                permissionState = PermissionState.Denied
                onPermissionDenied?.invoke()
            }
        )
    }

    if (showPermanentDenial) {
        PermissionPermanentDenialDialog(
            permission = permission,
            onOpenSettings = {
                showPermanentDenial = false
                context.openAppSettings()
            },
            onDismiss = {
                showPermanentDenial = false
                onPermissionDenied?.invoke()
            }
        )
    }
}

@Composable
private fun PermissionRationaleDialog(
    permission: AppPermission,
    onAllow: () -> Unit,
    onDeny: () -> Unit
) {
    Dialog(onDismissRequest = onDeny) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = permission.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = permission.rationale,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDeny,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Not Now")
                    }
                    Button(
                        onClick = onAllow,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Allow")
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionPermanentDenialDialog(
    permission: AppPermission,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        },
        title = { Text(permission.title) },
        text = {
            Text(
                text = permission.permanentDenialMessage,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(onClick = onOpenSettings) {
                Text("Open Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Skip")
            }
        }
    )
}

private const val PREFS_PERMISSION_DENIED = "permission_denied_prefs"

private fun isPermanentlyDenied(context: Context, permission: String): Boolean {
    val prefs = context.getSharedPreferences(PREFS_PERMISSION_DENIED, Context.MODE_PRIVATE)
    val key = "denied_once_$permission"
    return if (prefs.getBoolean(key, false)) {
        true
    } else {
        prefs.edit().putBoolean(key, true).apply()
        false
    }
}

@Composable
fun PermissionRequiredButton(
    permission: AppPermission,
    onGranted: () -> Unit,
    onPermanentlyDenied: (() -> Unit)? = null,
    content: @Composable (onClick: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    var showRationale by remember { mutableStateOf(false) }
    var showPermanentDenial by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onGranted()
        } else {
            val permanent = isPermanentlyDenied(context, permission.manifestPermission)
            if (permanent) {
                showPermanentDenial = true
                onPermanentlyDenied?.invoke()
            }
        }
    }

    val onClick: () -> Unit = {
        if (context.isPermissionGranted(permission.manifestPermission)) {
            onGranted()
        } else {
            showRationale = true
        }
    }

    content(onClick)

    if (showRationale) {
        PermissionRationaleDialog(
            permission = permission,
            onAllow = {
                showRationale = false
                launcher.launch(permission.manifestPermission)
            },
            onDeny = { showRationale = false }
        )
    }

    if (showPermanentDenial) {
        PermissionPermanentDenialDialog(
            permission = permission,
            onOpenSettings = {
                showPermanentDenial = false
                context.openAppSettings()
            },
            onDismiss = { showPermanentDenial = false }
        )
    }
}
