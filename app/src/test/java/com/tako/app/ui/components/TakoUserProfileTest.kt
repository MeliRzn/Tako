package com.tako.app.ui.components

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TakoUserProfileTest {
    @Test fun independentlyHandlesNoneFounderInfluenceAndBothBadges() {
        val none = TakoUserProfile.fromJson(JSONObject("{}"))
        val founder = TakoUserProfile.fromJson(JSONObject("""{"founder":true,"founder_icon":"/v1/badges/founder.png"}"""))
        val influence = TakoUserProfile.fromJson(JSONObject("""{"verified":true,"verified_icon":"/v1/badges/verified.png"}"""))
        val both = TakoUserProfile.fromJson(JSONObject("""{"founder":true,"verified":true}"""))
        assertFalse(none.founder); assertFalse(none.verified)
        assertTrue(founder.founder); assertFalse(founder.verified)
        assertFalse(influence.founder); assertTrue(influence.verified)
        assertTrue(both.founder); assertTrue(both.verified)
    }

    @Test fun partialProfileDoesNotClearPreviouslyKnownBadgesOrFields() {
        val original = TakoUserProfile.fromJson(JSONObject("""{"id":"u1","name":"Ana","founder":true,"verified":true,"followers_count":120000,"founder_icon":"/v1/badges/founder.png"}"""))
        val partial = original.mergePartial(JSONObject("""{"id":"u1","name":"Ana nova"}"""))
        assertTrue(partial.founder); assertTrue(partial.verified)
        assertEquals(120000L, partial.followersCount ?: -1L)
        assertEquals("/v1/badges/founder.png", partial.founderIcon)
        assertEquals("Ana nova", partial.name)
    }

    @Test fun officialBadgeFallbackAndUrlResolutionDoNotDuplicateV1() {
        assertEquals("https://tako.lagoshost.com.br/v1/badges/founder.png", resolveTakoResource("/v1/badges/founder.png"))
        assertEquals("https://tako.lagoshost.com.br/v1/badges/verified.png", resolveTakoResource(null, "/v1/badges/verified.png"))
        assertEquals("https://tako.lagoshost.com.br/v1/users/U1/avatar?v=42", resolveTakoResource("/v1/users/U1/avatar?v=42"))
        assertEquals("https://cdn.example.org/image.png", resolveTakoResource("https://cdn.example.org/image.png"))
        assertNull(resolveTakoResource("http://cdn.example.org/image.png"))
    }
}
