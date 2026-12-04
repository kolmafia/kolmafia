@file:Suppress("UnstableApiUsage")

pluginManagement {
  repositories {
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    gradlePluginPortal()
    mavenCentral()
  }
}

dependencyResolutionManagement {
  repositories {
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
  }
}

plugins {
  id("org.gradle.toolchains.foojay-resolver") version "1.0.0"
}

toolchainManagement {
  jvm {
    javaRepositories {
      repository("foojay") {
        resolverClass.set(org.gradle.toolchains.foojay.FoojayToolchainResolver::class.java)
      }
    }
  }
}

rootProject.name = "KoLmafia"
