package com.safonov.yamatv14.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkVerifierTest {

    private val first = byteArrayOf(1, 2, 3)
    private val second = byteArrayOf(4, 5, 6)

    @Test
    fun sameSingleCertificateMatches() {
        assertTrue(signaturesMatch(listOf(first), listOf(first.copyOf())))
    }

    @Test
    fun differentCertificateDoesNotMatch() {
        assertFalse(signaturesMatch(listOf(first), listOf(second)))
    }

    @Test
    fun emptyListsNeverMatch() {
        assertFalse(signaturesMatch(emptyList(), listOf(first)))
        assertFalse(signaturesMatch(listOf(first), emptyList()))
    }

    @Test
    fun differentSignerCountDoesNotMatch() {
        assertFalse(signaturesMatch(listOf(first, second), listOf(first)))
    }

    @Test
    fun sameSignerSetInDifferentOrderMatches() {
        assertTrue(signaturesMatch(listOf(first, second), listOf(second, first)))
    }
}
