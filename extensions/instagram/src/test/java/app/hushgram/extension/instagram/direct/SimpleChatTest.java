/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.direct;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SimpleChatTest {
    @Test
    public void theNameStandsInTheMiddleOrAsNearAsTheButtonsLeaveRoom() {
        assertEquals(540f, SimpleChat.axis(1080, 168, 912, 100), 0.001f);
        assertEquals("three call buttons", 500f, SimpleChat.axis(1080, 168, 600, 100), 0.001f);
        assertEquals("a name wider than the room", 384f, SimpleChat.axis(1080, 168, 600, 400), 0.001f);
    }
}
