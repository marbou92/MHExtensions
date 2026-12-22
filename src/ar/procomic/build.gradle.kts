import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "ProComic"
    versionCode = 59
    contentWarning = ContentWarning.MIXED

    source {
        baseUrl = "https://procomic.pro"
        lang = "ar"
        id = 6818345659309721544
        versionId = 2
    }

    deeplink {
        host("procomic.pro")
        host("procomic.net")
        path("/..*-..*")
    }
}

dependencies {
    implementation(project(":lib:cronet"))
    implementation(project(":lib:imagedecoder"))
}
