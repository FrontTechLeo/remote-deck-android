package com.limelight.deck;

import com.limelight.deck.core.SessionHistory;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SessionHistoryTest {

    @Test
    public void deduplicatesAndCapsAtEight() {
        SessionHistory history = new SessionHistory();
        for (int i = 1; i <= 10; i++) {
            history.add("msg-" + i);
        }
        assertEquals(8, history.items().size());
        assertEquals("msg-10", history.items().get(0));
        assertEquals("msg-3", history.items().get(7));

        history.add("msg-5");
        assertEquals("msg-5", history.items().get(0));
        assertEquals(8, history.items().size());

        history.clear();
        assertTrue(history.items().isEmpty());
    }
}
