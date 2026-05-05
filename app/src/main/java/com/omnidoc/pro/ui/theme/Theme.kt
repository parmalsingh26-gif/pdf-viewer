package com.omnidoc.pro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// ── Brand Colors ──────────────────────────────────────────────────────────────
val Primary      = Color(0xFF5B5BD6)   // Indigo
val PrimaryVariant = Color(0xFF7C7CFF)
val Secondary    = Color(0xFF00BFA5)

// ── Light Theme Colors (DEFAULT) ──────────────────────────────────────────────
val Background      = Color(0xFFF5F5F7)   // Very light gray
val Surface         = Color(0xFFFFFFFF)   // Pure white
val SurfaceVariant  = Color(0xFFEDEDF5)   // Light lavender gray
val CardSurface     = Color(0xFFF0F0F8)
val OnPrimary       = Color(0xFFFFFFFF)
val OnBackground    = Color(0xFF1A1A2E)   // Near-black text
val OnSurface       = Color(0xFF2C2C3E)
val OnSurfaceVariant = Color(0xFF6B6B85)
val Error           = Color(0xFFE53935)

// ── Document type badge colors ─────────────────────────────────────────────────
val PdfRed    = Color(0xFFEF5350)
val DocBlue   = Color(0xFF2979FF)
val XlsGreen  = Color(0xFF43A047)
val PptOrange = Color(0xFFFF7043)
val TxtGray   = Color(0xFF90A4AE)
val ImgPurple = Color(0xFFAB47BC)

// ── Night / Dark Theme Colors ─────────────────────────────────────────────────
val LightBackground      = Color(0xFFF5F5F7)
val LightSurface         = Color(0xFFFFFFFF)
val LightSurfaceVariant  = Color(0xFFEDEDF5)
val LightCardSurface     = Color(0xFFF0F0F8)
val LightOnBackground    = Color(0xFF1A1A2E)
val LightOnSurface       = Color(0xFF2C2C3E)
val LightOnSurfaceVariant = Color(0xFF6B6B85)

// ── Spreadsheet Colors ────────────────────────────────────────────────────────
val XlsHeaderGreen   = Color(0xFF217346)
val XlsGridBorder    = Color(0xFFD6D6D6)
val XlsGridBorderDark = Color(0xFF3A3A5A)
val XlsColHeader     = Color(0xFFE7E7E7)
val XlsColHeaderDark = Color(0xFF2A2A45)
val XlsFormulaBar    = Color(0xFFF1F1F1)
val XlsFormulaBarDark = Color(0xFF1A1A2E)

private val LightColorScheme = lightColorScheme(
    primary          = Primary,
    secondary        = Secondary,
    background       = Background,
    surface          = Surface,
    onPrimary        = OnPrimary,
    onBackground     = OnBackground,
    onSurface        = OnSurface,
    onSurfaceVariant = OnSurfaceVariant,
    error            = Error,
    surfaceVariant   = SurfaceVariant
)

@Composable
fun OmniDocTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        content = content
    )
}
