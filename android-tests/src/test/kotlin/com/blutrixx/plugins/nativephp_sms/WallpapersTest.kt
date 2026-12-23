package com.blutrixx.plugins.nativephp_sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WallpapersTest : DbTestBase() {

    @Test fun aWallpaperNameNeverReachesTheAppsOtherFiles() {
        for (name in listOf("../databases/sms.sqlite", "/etc/hosts", "x.jpg", "../wallpapers/../sms.sqlite")) {
            assertThrows(Wallpapers.BadName::class.java) { Wallpapers.read(context, name) }
            assertThrows(Wallpapers.BadName::class.java) { Wallpapers.delete(context, name) }
        }
    }

    @Test fun aKeptPictureComesBackAsADataUrlUntilItIsDeleted() {
        val name = "0b8e4a0c-5f0e-4d43-9d6a-2a1f3c4d5e6f.jpg"
        File(context.filesDir, "wallpapers").apply { mkdirs() }.resolve(name).writeBytes(byteArrayOf(1, 2, 3))
        assertEquals("data:image/jpeg;base64,AQID", Wallpapers.read(context, name))
        assertTrue(Wallpapers.delete(context, name))
        assertNull(Wallpapers.read(context, name))
        assertFalse(Wallpapers.delete(context, name))
    }
}
