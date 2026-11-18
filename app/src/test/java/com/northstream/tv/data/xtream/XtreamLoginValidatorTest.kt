package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.data.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamLoginValidatorTest {

    private fun draft(
        name: String = "",
        server: String = "http://panel.example:8080",
        username: String = "testuser",
        password: String = "synthetic-pass",
    ) = XtreamLoginDraft(name, server, username, password)

    @Test
    fun `valid credentials produce a normalised xtream profile`() {
        val validation = XtreamLoginValidator.validate(
            draft(server = "  panel.example:8080/  "),
        )

        assertTrue(validation.isValid)
        assertTrue(validation.errors.isEmpty())
        assertEquals("http://panel.example:8080", validation.normalizedServer)

        val source = XtreamLoginValidator.toSource(
            draft = draft(server = "panel.example:8080/"),
            id = "profile-1",
            outputFormats = listOf("M3U8", "ts", "ts"),
        )

        checkNotNull(source)
        assertEquals("profile-1", source.id)
        assertEquals(SourceType.XTREAM, source.type)
        assertEquals("http://panel.example:8080", source.url)
        assertEquals("testuser", source.username)
        assertEquals("synthetic-pass", source.password)
        assertEquals(listOf("m3u8", "ts"), source.outputFormats)
    }

    @Test
    fun `blank server is rejected with a concrete hint`() {
        val validation = XtreamLoginValidator.validate(draft(server = "  "))

        assertFalse(validation.isValid)
        assertNull(validation.normalizedServer)
        assertEquals(
            R.string.validation_server_required,
            validation.errors.getValue(XtreamLoginField.SERVER).resId,
        )
    }

    @Test
    fun `non http schemes are rejected`() {
        val validation = XtreamLoginValidator.validate(draft(server = "ftp://panel.example"))

        assertFalse(validation.isValid)
        assertEquals(
            R.string.validation_server_invalid,
            validation.errors.getValue(XtreamLoginField.SERVER).resId,
        )
    }

    @Test
    fun `server addresses with a path are rejected`() {
        val validation = XtreamLoginValidator.validate(
            draft(server = "http://panel.example:8080/get.php?username=a&password=b"),
        )

        assertFalse(validation.isValid)
        assertEquals(
            R.string.validation_server_invalid,
            validation.errors.getValue(XtreamLoginField.SERVER).resId,
        )
    }

    @Test
    fun `pasted player api urls are reduced to the base address`() {
        val validation = XtreamLoginValidator.validate(
            draft(server = "https://panel.example/player_api.php?username=a&password=b"),
        )

        assertTrue(validation.isValid)
        assertEquals("https://panel.example", validation.normalizedServer)
    }

    @Test
    fun `username and password are required`() {
        val validation = XtreamLoginValidator.validate(
            draft(username = " ", password = ""),
        )

        assertFalse(validation.isValid)
        assertEquals(
            R.string.validation_username_required,
            validation.errors.getValue(XtreamLoginField.USERNAME).resId,
        )
        assertEquals(
            R.string.validation_password_required,
            validation.errors.getValue(XtreamLoginField.PASSWORD).resId,
        )
    }

    @Test
    fun `profile name is optional and gets a readable default`() {
        val validation = XtreamLoginValidator.validate(draft(name = "   "))
        assertTrue(validation.isValid)

        val source = checkNotNull(
            XtreamLoginValidator.toSource(draft(name = "  "), id = "p"),
        )
        assertEquals("Xtream · testuser", source.name)
    }

    @Test
    fun `custom profile name is trimmed and kept`() {
        val source = checkNotNull(
            XtreamLoginValidator.toSource(draft(name = "  Vardagsrum  "), id = "p"),
        )
        assertEquals("Vardagsrum", source.name)
    }

    @Test
    fun `invalid drafts cannot be converted to a profile`() {
        assertNull(XtreamLoginValidator.toSource(draft(server = ""), id = "p"))
        assertNull(XtreamLoginValidator.toSource(draft(password = ""), id = "p"))
    }
}
