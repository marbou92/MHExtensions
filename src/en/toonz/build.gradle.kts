import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Toonz"
    versionCode = 9
    contentWarning = ContentWarning.MIXED

    source {
        lang = "en"
        baseUrl = "https://toonz.to"
    }

    deeplink {
        host("toonz.to")
        path("/manga/..*")
        path("/manhwa/..*")
        path("/adult/..*")
    }
}
