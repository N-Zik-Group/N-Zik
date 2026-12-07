package app.n_zik.android.updater.services

import app.n_zik.android.updater.models.GithubRelease

internal object UpdaterReleaseFixtures {
    fun build(name: String) = GithubRelease.Build(
        id = 1u,
        url = "https://api.github.com/repos/N-Zik-Group/N-Zik/releases/assets/1",
        name = name,
        size = 1u,
        createdAt = "2026-10-13T04:59:11Z",
        downloadUrl = "https://github.com/N-Zik-Group/N-Zik/releases/download/v8.4.0-dev-20261013/$name"
    )

    fun release(tagName: String, vararg builds: GithubRelease.Build): GithubRelease = GithubRelease(
        id = 1u,
        tagName = tagName,
        name = tagName,
        body = "",
        builds = builds.toList()
    )
}
