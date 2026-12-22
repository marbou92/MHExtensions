import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Atsumaru"
    versionCode = 30
    contentWarning = ContentWarning.MIXED

    source {
        lang = "en"
        baseUrl = "https://atsu.moe"
        id = 6354986011843597399
        versionId = 2
    }

    deeplink {
        path("/manga/..*")
        path("/read/..*")
    }
}
