import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "MKissa"
    versionCode = 27
    contentWarning = ContentWarning.MIXED

    source {
        lang = "en"
        baseUrl = "https://mkissa.to"
    }

    deeplink {
        host("mkissa.to")
        path("/manga/..*")
    }
}
