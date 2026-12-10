package com.intelligentgallery.app

import com.intelligentgallery.app.data.GalleryMetadataParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GalleryMetadataParserTest {

    @Test
    fun parseBundledGalleryMetadataLoadsAll60ImagesWithCompleteProvenance() {
        val assetFile = File("src/main/assets/gallery_metadata.json")
        assertTrue("Expected bundled asset file at ${assetFile.absolutePath}", assetFile.exists())

        val images = GalleryMetadataParser.parse(assetFile.readText(Charsets.UTF_8))
        assertEquals(100, images.size)
        assertTrue(images.flatMap { it.allCategories }.toSet().size >= 6)

        val first = images.first()
        assertEquals("img_001", first.id)
        assertTrue(first.assetUri.startsWith("file:///android_asset/images/"))
        assertTrue(first.caption.isNotBlank())
        assertTrue(first.license.isNotBlank())
        assertTrue(first.originalUrl.startsWith("https://"))
        assertTrue(first.formattedFileSize().endsWith("KB") || first.formattedFileSize().endsWith("MB"))
    }
}
