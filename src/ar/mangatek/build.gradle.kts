import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "MangaTek"
    versionCode = 12
    contentWarning = ContentWarning.SAFE

    source {
        lang = "ar"
        baseUrl = "https://mangatek.com"
    }

    deeplink {
        host("mangatek.com")
        host("www.mangatek.com")
        path("/manga/..*")
        path("/reader/..*")
    }
}
