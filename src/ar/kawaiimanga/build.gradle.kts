import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Kawaiimanga"
    versionCode = 6
    contentWarning = ContentWarning.MIXED

    source {
        lang = "ar"
        baseUrl = "https://kawaiimanga.org"
    }

    deeplink {
        host("kawaiimanga.org")
        host("www.kawaiimanga.org")
        path("/manga/..*")
    }
}
