pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "familyplaner"

include(":shared")
include(":server")
// Die Android-App wird nur gebaut, wenn kein reiner Server-Build angefordert ist (z. B. im Docker-Image).
if (System.getenv("FP_SERVER_ONLY") == null) {
    include(":app")
}
