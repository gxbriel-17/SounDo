pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://ads.maven.yandex.net/") }
        maven { url = uri("https://nexus-external.rustore.ru/repository/maven-rustore-exposed") }
    }
}

rootProject.name = "SoundCloudDownload"
include(":app")
include(":benchmark")
