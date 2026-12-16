# Minification is off for release builds (isMinifyEnabled = false in app/build.gradle.kts), so
# these rules are not applied today. They are kept so that turning it on does not break the
# HTTP server, which NanoHTTPD builds by reflection-free code but ships its own logging.
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**
