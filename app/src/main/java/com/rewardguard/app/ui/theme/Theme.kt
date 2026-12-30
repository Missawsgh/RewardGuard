package com.rewardguard.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val EmeraldPrimary = Color(0xFF10B981)
val EmeraldOnPrimary = Color(0xFF022C22)
val EmeraldContainer = Color(0xFF064E3B)
val AmberReward = Color(0xFFF59E0B)
val AmberContainer = Color(0xFF451A03)
val RoseBlocked = Color(0xFFF43F5E)
val SlateBackground = Color(0xFF0B1120)
val SlateSurface = Color(0xFF111827)
val SlateSurfaceVariant = Color(0xFF1E293B)
val SlateTextPrimary = Color(0xFFF8FAFC)
val SlateTextSecondary = Color(0xFF94A3B8)

private val RewardGuardDarkScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = AmberReward,
    onSecondary = Color(0xFF2B1600),
    secondaryContainer = AmberContainer,
    onSecondaryContainer = Color(0xFFFDE68A),
    error = RoseBlocked,
    background = SlateBackground,
    onBackground = SlateTextPrimary,
    surface = SlateSurface,
    onSurface = SlateTextPrimary,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = SlateTextSecondary,
    outline = Color(0xFF334155)
)

@Composable
fun RewardGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RewardGuardDarkScheme,
        content = content
    )
}
