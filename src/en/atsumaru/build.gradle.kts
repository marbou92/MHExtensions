import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Atsumaru"
    versionCode = 29
    contentWarning = ContentWarning.MIXED

    source {
        lang = "en"
        baseUrl = "https://atsu.moe"
    }

    deeplink {
        host("atsu.moe")
        path("/manga/..*")
    }
}
