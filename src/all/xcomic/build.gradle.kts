import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "XComic"
    versionCode = 7
    contentWarning = ContentWarning.MIXED

    source {
        lang = "all"
        baseUrl = "https://xcomic.me"
    }

    deeplink {
        host("xcomic.me")
        host("xcomic.net")
        host("comik.to")
        host("yona.to")
        path("/title/..*")
        path("/chapter/..*")
    }
}
