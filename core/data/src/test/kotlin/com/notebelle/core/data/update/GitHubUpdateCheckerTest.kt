package com.notebelle.core.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateCheckerTest {

    @Test
    fun semverComparisonHandlesPrereleasesAndStableCorrectly() {
        assertTrue(GitHubUpdateChecker.compareVersions("v1.0.0-beta.2", "1.0.0-beta.1") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("v1.0.0-beta.10", "v1.0.0-beta.2") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("v1.0.0-rc.1", "v1.0.0-beta.9") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("v1.0.0", "1.0.0-beta.1") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("v1.0.1", "v1.0.0") > 0)
        assertTrue(GitHubUpdateChecker.compareVersions("v1.2.0", "v1.1.9") > 0)
        assertEquals(0, GitHubUpdateChecker.compareVersions("v1.0.0-beta.1", "1.0.0-beta.1"))
        assertTrue(GitHubUpdateChecker.compareVersions("1.0.0-beta.1", "1.0.0") < 0)
    }

    @Test
    fun parseAndEvaluateSelectsHighestNonDraftAndArm64Apk() {
        val sampleJson = """
            [
              {
                "tag_name": "v1.0.0-beta.3",
                "name": "VGnotes v1.0.0-beta.3 (Draft)",
                "body": "Work in progress",
                "html_url": "https://github.com/pacale/vgnotes/releases/tag/v1.0.0-beta.3",
                "draft": true,
                "prerelease": true,
                "assets": []
              },
              {
                "tag_name": "v1.0.0-beta.2",
                "name": "VGnotes v1.0.0-beta.2",
                "body": "- Fix latency\n- Better PDF zoom",
                "html_url": "https://github.com/pacale/vgnotes/releases/tag/v1.0.0-beta.2",
                "draft": false,
                "prerelease": true,
                "published_at": "2026-12-12T10:00:00Z",
                "assets": [
                  {
                    "name": "SHA256SUMS.txt",
                    "browser_download_url": "https://github.com/pacale/vgnotes/releases/download/v1.0.0-beta.2/SHA256SUMS.txt",
                    "size": 128
                  },
                  {
                    "name": "VGnotes-v1.0.0-beta.2-arm64.apk",
                    "browser_download_url": "https://github.com/pacale/vgnotes/releases/download/v1.0.0-beta.2/VGnotes-v1.0.0-beta.2-arm64.apk",
                    "size": 61234567
                  }
                ]
              }
            ]
        """.trimIndent()

        val result = GitHubUpdateChecker.parseAndEvaluate(sampleJson, currentVersion = "1.0.0-beta.1")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val avail = result as UpdateCheckResult.UpdateAvailable
        assertEquals("v1.0.0-beta.2", avail.release.tagName)
        assertEquals(
            "https://github.com/pacale/vgnotes/releases/download/v1.0.0-beta.2/VGnotes-v1.0.0-beta.2-arm64.apk",
            avail.release.apkDownloadUrl,
        )
        assertEquals(61234567L, avail.release.apkSizeBytes)
        assertTrue(avail.release.isPrerelease)
    }

    @Test
    fun parseAndEvaluateReportsUpToDateWhenAlreadyOnLatest() {
        val sampleJson = """
            [
              {
                "tag_name": "v1.0.0-beta.1",
                "name": "VGnotes v1.0.0-beta.1",
                "html_url": "https://github.com/pacale/vgnotes/releases/tag/v1.0.0-beta.1",
                "draft": false,
                "prerelease": true,
                "assets": []
              }
            ]
        """.trimIndent()

        val result = GitHubUpdateChecker.parseAndEvaluate(sampleJson, currentVersion = "1.0.0-beta.1")
        assertTrue(result is UpdateCheckResult.UpToDate)
        assertEquals("v1.0.0-beta.1", (result as UpdateCheckResult.UpToDate).latestTag)
    }

    @Test
    fun untrustedApkHostIsRejected() {
        val sampleJson = """
            [
              {
                "tag_name": "v1.0.1",
                "name": "VGnotes v1.0.1",
                "html_url": "https://evil.example.com/phish",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "VGnotes-v1.0.1-arm64.apk",
                    "browser_download_url": "https://evil.example.com/fake.apk",
                    "size": 1000
                  }
                ]
              }
            ]
        """.trimIndent()

        val result = GitHubUpdateChecker.parseAndEvaluate(sampleJson, currentVersion = "1.0.0")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val avail = result as UpdateCheckResult.UpdateAvailable
        assertNull(avail.release.apkDownloadUrl)
        assertEquals(GitHubUpdateChecker.RELEASES_PAGE_URL, avail.release.htmlUrl)
    }
}
