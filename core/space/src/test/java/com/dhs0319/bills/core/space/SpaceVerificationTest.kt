package com.dhs0319.bills.core.space

import com.dhs0319.bills.core.model.SpaceVerification
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpaceVerificationTest {
    @Test fun readsVerificationSeparatelyFromTheSignature() {
        val card = JSONObject("""{
            "sign":"个人简介",
            "official_verify":{"type":0,"desc":" 2024百大UP主、知名汽车UP主 "},
            "Official":{"type":0,"title":"知名汽车UP主"}
        }""")
        assertEquals(SpaceVerification("2024百大UP主、知名汽车UP主", false), parseSpaceVerification(card))
    }

    @Test fun readsOrganizationTitleWhenTheDescriptionIsMissing() {
        val card = JSONObject("""{"official_verify":{"desc":null},"Official":{"type":1,"title":"官方账号"}}""")
        assertEquals(SpaceVerification("官方账号", true), parseSpaceVerification(card))
    }

    @Test fun omitsUnverifiedAndEmptyDescriptions() {
        assertNull(parseSpaceVerification(null))
        assertNull(parseSpaceVerification(JSONObject("""{"official_verify":{"type":-1,"desc":"未认证"}}""")))
        assertNull(parseSpaceVerification(JSONObject("""{"official_verify":{"type":0,"desc":" "}}""")))
    }
}
