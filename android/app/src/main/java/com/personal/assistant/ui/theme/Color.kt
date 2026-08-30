package com.personal.assistant.ui.theme

import androidx.compose.ui.graphics.Color

// ══════════════════════════════════════════════
// FRIDAY HUD — Sci-Fi Color Palette
// ══════════════════════════════════════════════

// Backgrounds
val HudBackground = Color(0xFF080C14)       // Deep navy-black root
val HudSurface = Color(0xFF0D1520)          // Elevated panels
val HudCardFill = Color(0xFF0A1628)         // Card interiors
val HudCardFillLight = Color(0xFF0F1D30)    // Slightly lighter card variant

// Primary Accent — Electric Cyan
val CyanPrimary = Color(0xFF00D4FF)         // Primary accent
val CyanDim = Color(0x6600D4FF)             // 40% opacity borders/inactive
val CyanGlow = Color(0x3300D4FF)            // 20% opacity ambient glow
val CyanSubtle = Color(0x1A00D4FF)          // 10% opacity backgrounds
val CyanBright = Color(0xFFB0EEFF)          // Highlight/bright text

// Text Hierarchy
val TextPrimary = Color(0xFFE2E8F0)         // Slate-200 high emphasis
val TextSecondary = Color(0xFF64748B)       // Slate-500 medium emphasis
val TextMuted = Color(0xFF475569)           // Slate-600 low emphasis
val TextCyan = Color(0xFF00D4FF)            // Accent text

// Status Colors
val StatusGreen = Color(0xFF00FF88)         // Online, completed, success
val StatusRed = Color(0xFFFF3B3B)           // Error, critical, offline
val StatusAmber = Color(0xFFFFAA00)         // Warning, pending

// ══════════════════════════════════════════════
// Legacy Aliases (backward compatibility)
// ══════════════════════════════════════════════
val PrimaryDark = HudBackground
val SecondaryDark = HudSurface
val SurfaceDark = HudSurface
val AccentBlue = CyanPrimary
val AccentTeal = CyanPrimary                // Map teal to cyan in HUD theme
val CardBackground = HudCardFill
val BorderColor = CyanDim
val ErrorRed = StatusRed
val SuccessGreen = StatusGreen
val WarningAmber = StatusAmber
