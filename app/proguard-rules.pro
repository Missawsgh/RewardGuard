# Keep Android components declared in merged manifest (aapt_rules also handles these)
-keep class * extends android.net.VpnService
-keep class * extends android.service.quicksettings.TileService
-keep class * extends android.accessibilityservice.AccessibilityService
