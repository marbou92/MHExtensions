import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "MangaSwat"
    versionCode = 6
    contentWarning = ContentWarning.SAFE

    source {
        lang = "ar"
        versionId = 2
        baseUrl {
            custom("https://meshmanga.com")
        }
    }
}
