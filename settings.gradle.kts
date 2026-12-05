@file:Suppress("UnstableApiUsage")

pluginManagement {
  repositories {
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    gradlePluginPortal()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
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
