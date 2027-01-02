package com.openmaic.nativeapp.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseUrlTest {
    @Test
    fun addsHttpsWhenSchemeMissing() {
        assertEquals("https://api.example.com/v1", BaseUrl.normalize("api.example.com/v1").getOrThrow())
    }

    @Test
    fun stripsTrailingSlash() {
        assertEquals("https://api.example.com/v1", BaseUrl.normalize("https://api.example.com/v1/").getOrThrow())
    }

    @Test
    fun stripsEndpointSuffixes() {
        assertEquals(
            "https://api.example.com/v1",
            BaseUrl.normalize("https://api.example.com/v1/chat/completions").getOrThrow(),
        )
        assertEquals(
            "https://api.example.com/v1",
            BaseUrl.normalize("https://api.example.com/v1/models/").getOrThrow(),
        )
    }

    @Test
    fun keepsRootHost() {
        assertEquals("https://api.example.com", BaseUrl.normalize("https://api.example.com/").getOrThrow())
    }

    @Test
    fun acceptsExplicitHttp() {
        assertEquals("http://localhost:11434/v1", BaseUrl.normalize("http://localhost:11434/v1").getOrThrow())
    }

    @Test
    fun rejectsBlank() {
        assertTrue(BaseUrl.normalize("   ").isFailure)
    }

    @Test
    fun rejectsNonHttpScheme() {
        assertTrue(BaseUrl.normalize("ftp://example.com/v1").isFailure)
    }

    @Test
    fun rejectsQueryAndFragment() {
        assertTrue(BaseUrl.normalize("https://example.com/v1?x=1").isFailure)
        assertTrue(BaseUrl.normalize("https://example.com/v1#frag").isFailure)
    }

    @Test
    fun rejectsWhitespace() {
        assertTrue(BaseUrl.normalize("https://exa mple.com").isFailure)
    }
}
