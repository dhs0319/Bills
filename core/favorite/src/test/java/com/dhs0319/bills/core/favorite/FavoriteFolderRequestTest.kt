package com.dhs0319.bills.core.favorite

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteFolderRequestTest {
    @Test
    fun creationUsesFullIdAndServerTitle() {
        val original = FavoriteFolderInfo(title = "旅行", isPublic = false)
        val saved = original.withSavedData(JSONObject("""{"id":4212345601,"fid":42123456,"title":"旅行记"}"""))
        assertEquals(4212345601L, saved.mediaId)
        assertEquals("旅行记", saved.title)
        assertFalse(saved.isPublic)
        assertEquals(original, original.withSavedData(JSONObject("""{"fid":42123456}""")))
        assertEquals(4212345601L, original.withSavedData(JSONObject("""{"media_id":"4212345601"}""")).mediaId)
    }

    @Test
    fun deleteUsesOnlyTheFullMediaId() {
        assertEquals(mapOf("media_ids" to "4212345601"), deleteFolderParams(4212345601L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun deleteRejectsMissingId() {
        deleteFolderParams(0L)
    }

    @Test
    fun publicFolderOmitsUnusedCover() {
        assertEquals(
            mapOf("title" to "旅行", "intro" to "", "privacy" to "0"),
            folderParams(null, FavoriteFolderInfo(title = "旅行"))
        )
    }

    @Test
    fun privateFolderIncludesUploadedCoverAndIntro() {
        val cover = "https://example.org/cover.jpg"
        assertEquals(
            mapOf("title" to "收藏", "intro" to "简介", "privacy" to "1", "cover" to cover),
            folderParams(null, FavoriteFolderInfo("收藏", "简介", isPublic = false, cover = cover))
        )
    }

    @Test
    fun listVisibilityUsesFlagsOrDescriptionWithoutAssumingPublic() {
        assertEquals(true, JSONObject().put("attr", 22).folderVisibility())
        assertEquals(false, JSONObject().put("attr", 23).folderVisibility())
        assertEquals(true, JSONObject().put("attr_desc", "0个内容 · 公开").folderVisibility())
        assertEquals(false, JSONObject().put("attr_desc", "私密 · 6个内容").folderVisibility())
        assertEquals(false, JSONObject().put("attr_desc", "不公开").folderVisibility())
        assertEquals(null, JSONObject().put("attr_desc", "0个内容").folderVisibility())
    }

    @Test
    fun editUsesFullIdAndClearsRemovedCover() {
        val data = JSONObject("""{"id":1201,"fid":12,"mid":1,"attr":55,"title":"旅行","intro":"简介","cover":"http://example.org/a.jpg"}""")
        val info = mapFolderInfo(data, 1201, 1)
        assertFalse(info.isDefault)
        assertFalse(info.isPublic)
        assertEquals("https://example.org/a.jpg", info.cover)
        assertEquals("https://example.org/a.jpg", folderParams(1201, info)["cover"])
        assertEquals(
            mapOf("media_id" to "1201", "title" to "旅行", "intro" to "简介", "privacy" to "1", "cover" to ""),
            folderParams(1201, info.copy(cover = null))
        )
    }

    @Test
    fun remoteCoverCannotBeTreatedAsAPickedImage() {
        val data = JSONObject().put("cover", "content://test/cover")
        assertEquals(null, data.remoteFolderCover())
        assertEquals("https://example.org/a.jpg", data.put("cover", "//example.org/a.jpg").remoteFolderCover())
    }

    @Test
    fun defaultAndPrivacyFlagsAreIndependentOfTitle() {
        val data = JSONObject("""{"id":1201,"mid":1,"attr":20,"title":"默认","intro":null,"cover":null}""")
        val info = mapFolderInfo(data, 1201, 1)
        assertTrue(info.isDefault)
        assertTrue(info.isPublic)
        assertEquals("", info.intro)
        assertEquals(null, info.cover)
        assertFalse(mapFolderInfo(data.put("attr", 21), 1201, 1).isPublic)
        assertFalse(mapFolderInfo(data.put("attr", 22), 1201, 1).isDefault)
    }

    @Test(expected = IllegalStateException::class)
    fun cannotEditAnotherUsersFolder() {
        mapFolderInfo(JSONObject("""{"id":1201,"mid":1,"attr":22,"title":"旅行"}"""), 1201, 2)
    }

    @Test(expected = IllegalStateException::class)
    fun missingAttributesNeverDefaultToPublic() {
        mapFolderInfo(JSONObject("""{"id":1201,"mid":1,"title":"旅行"}"""), 1201, 1)
    }
}
