package io.github.cainiao47.bucang

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupRulesTest {
    @Test fun cleanupRetainsItsNewCopyAndIgnoresManualAndOtherDevices() {
        val latest = "bucang-auto-abcd1234-20261208-120000-0123abcd.zip"
        val older = "bucang-auto-abcd1234-20261207-120000-0123abcd.zip"
        val manual = "bucang-20261207-120000-0123abcd.zip"
        val other = "bucang-auto-cafe1234-20261207-120000-0123abcd.zip"
        val owned = Regex("bucang-auto-abcd1234-.*")
        assertEquals(listOf(older), automaticCopiesToPrune(listOf(latest, older, manual, other), owned, latest, 1))
        assertThrows(IllegalStateException::class.java) {
            automaticCopiesToPrune(listOf(older, manual, other), owned, latest, 1)
        }
    }

    @Test fun davListOnlyAcceptsImmediateChildrenOfTheConfiguredFolder() {
        val root = "https://example.com/dav/布仓/".toHttpUrl()
        val name = "bucang-20261208-120000-0123abcd.zip"
        assertEquals(name, webDavBackupChild(root, name))
        assertEquals(name, webDavBackupChild(root, "/dav/%E5%B8%83%E4%BB%93/$name"))
        assertNull(webDavBackupChild(root, "nested/$name"))
        assertNull(webDavBackupChild(root, "../$name"))
        assertNull(webDavBackupChild(root, "https://another.example/dav/布仓/$name"))
        assertNull(webDavBackupChild(root, "$name/"))
    }
}
