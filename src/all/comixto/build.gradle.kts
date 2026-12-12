import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Comix"
    versionCode = 53
    contentWarning = ContentWarning.MIXED
    libVersion = "1.4"

    source {
        lang = "all"
        baseUrl = "https://comix.li"
    }

    deeplink {
        host("comix.li")
        host("comix.st")
        host("comix.ws")
        path("/title/..*")
    }
}
