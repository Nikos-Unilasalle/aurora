package com.aurora.irc.net

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MentionMatcherTest {

    @Test
    fun `matches the nick as a whole token`() {
        assertTrue(MentionMatcher.isHighlight("hey nova, look here", "nova"))
    }

    @Test
    fun `is case-insensitive`() {
        assertTrue(MentionMatcher.isHighlight("NOVA is back", "nova"))
    }

    @Test
    fun `does not match a nick embedded in a longer word`() {
        assertFalse(MentionMatcher.isHighlight("supernova exploded", "nova"))
        assertFalse(MentionMatcher.isHighlight("novalue here", "nova"))
    }

    @Test
    fun `matches when flanked by punctuation`() {
        assertTrue(MentionMatcher.isHighlight("(nova) ping", "nova"))
        assertTrue(MentionMatcher.isHighlight("nova: hi", "nova"))
    }

    @Test
    fun `handles IRC special characters in the nick`() {
        assertTrue(MentionMatcher.isHighlight("hi foo|bar there", "foo|bar"))
        assertFalse(MentionMatcher.isHighlight("foo|barbaz", "foo|bar"))
    }

    @Test
    fun `matches custom keywords beyond the nick`() {
        assertTrue(MentionMatcher.isHighlight("the release shipped", "nova", listOf("release")))
        assertFalse(MentionMatcher.isHighlight("nothing relevant", "nova", listOf("release")))
    }

    @Test
    fun `blank nick and keywords never match`() {
        assertFalse(MentionMatcher.isHighlight("anything at all", "", emptyList()))
    }
}
