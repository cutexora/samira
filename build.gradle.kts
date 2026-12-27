buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:8.4.2")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:1.9.24")
        classpath("androidx.navigation:navigation-safe-args-gradle-plugin:2.7.7")
    }
}

plugins {
    id("com.android.application") apply false
    id("org.jetbrains.kotlin.android") apply false
    id("androidx.navigation.safeargs") apply false
}

allprojects {
    configurations.implementation {
        resolutionStrategy.force("org.jetbrains.kotlin:kotlin-stdlib:1.9.24")
    }
}
