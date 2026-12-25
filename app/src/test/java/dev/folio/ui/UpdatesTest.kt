package dev.folio.ui

import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    @Test fun currentVersionNeedsNoApk() {
        assertEquals(Latest("v1.6.7", null), parseLatest("""{"tag_name":"v1.6.7"}""", "1.6.7"))
    }

    @Test fun newerReleaseWithoutApkStillHasTag() {
        assertEquals(Latest("v1.6.7", null), parseLatest("""{"tag_name":"v1.6.7","assets":[]}""", "1.6.6"))
    }

    @Test fun newerReleaseHasVerifiedDownloadLocation() {
        val url = "https://github.com/marusikko/INDEX_IT/releases/download/v1.6.7/test.apk"
        val body = """{"tag_name":"v1.6.7","assets":[{"browser_download_url":"$url","size":123}]}"""
        assertEquals(url, parseLatest(body, "1.6.6").apk?.url)
        assertNull(parseLatest(body.replace("github.com", "example.org"), "1.6.6").apk)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidTagIsNotLatest() {
        parseLatest("""{"tag_name":"unknown"}""", "1.6.7")
    }

    @Test fun compareNumericParts() {
        assertTrue(newerVersion("v1.10","1.9.9"))
        assertTrue(newerVersion("v1.6.3","1.6.2"))
        assertFalse(newerVersion("v1.6.2","1.6.2"))
        assertFalse(newerVersion("v1.6.0","1.6"))
        assertFalse(newerVersion("v1.5","1.6.2"))
        assertFalse(newerVersion("v2.0-beta","1.6.2"))
    }
}
