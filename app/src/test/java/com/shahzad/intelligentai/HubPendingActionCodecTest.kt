package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HubPendingActionCodecTest {
    @Test
    fun roundTripPreservesOrderUnicodePayloadAndError() {
        val rows = listOf(
            HubPendingAction("a1", "group-1", "GROUP_DETAILS", """{"name":"مرحبا \"VIP\""}""", "2026-12-08T12:00:00Z"),
            HubPendingAction("a2", "channel-1", "CHANNEL_VISIBILITY", """{"visibility":"SHOW"}""", "2026-12-08T12:01:00Z", "Network unavailable")
        )

        assertEquals(rows, HubPendingActionCodec.decode(HubPendingActionCodec.encode(rows)))
    }

    @Test
    fun malformedOrMissingStorageReturnsEmptyQueue() {
        assertTrue(HubPendingActionCodec.decode(null).isEmpty())
        assertTrue(HubPendingActionCodec.decode("").isEmpty())
        assertTrue(HubPendingActionCodec.decode("{not-json").isEmpty())
    }

    @Test
    fun incompleteRowsAreDiscardedWithoutDroppingValidRows() {
        val raw = """[
            {"id":"ok","chatId":"group-1","kind":"GROUP_DETAILS","payload":"{}","createdAt":"now","error":""},
            {"id":"","chatId":"group-2","kind":"GROUP_DETAILS","payload":"{}","createdAt":"now"},
            {"id":"missing-payload","chatId":"group-3","kind":"GROUP_DETAILS","payload":"","createdAt":"now"}
        ]"""

        assertEquals(listOf("ok"), HubPendingActionCodec.decode(raw).map { it.id })
    }

    @Test
    fun emptyQueueEncodesAsEmptyJsonArray() {
        assertEquals("[]", HubPendingActionCodec.encode(emptyList()))
    }
}
