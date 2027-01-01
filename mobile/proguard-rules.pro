# The speech library is called from C by name.
-keep class com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
# The parts of JNA made for a desktop, which Android has not and nothing here calls.
-dontwarn java.awt.**
