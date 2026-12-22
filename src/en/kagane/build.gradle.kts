import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Kagane"
    versionCode = 55
    contentWarning = ContentWarning.MIXED

    source {
        lang = "en"
        baseUrl = "https://kagane.moe"
    }

    deeplink {
        host("kagane.si")
        host("kagane.cx")
        host("kagane.moe")
        host("kagane.net")
        path("/series/..*")
    }
}
