// Versions live in gradle/libs.versions.toml. They are known, released versions that work together;
// Android Studio will offer newer ones. Update them one at a time and rebuild after each.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
