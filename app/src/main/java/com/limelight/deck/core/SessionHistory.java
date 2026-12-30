package com.limelight.deck.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * In-memory recent IME send history (max 8 entries). Never persisted to disk and cleared on session end.
 */
public final class SessionHistory {
    public static final int DEFAULT_MAX_SIZE = 8;

    private final int maxSize;
    private final List<String> items = new ArrayList<>();

    public SessionHistory() {
        this(DEFAULT_MAX_SIZE);
    }

    public SessionHistory(int maxSize) {
        this.maxSize = Math.max(1, maxSize);
    }

    public void add(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        items.remove(text);
        items.add(0, text);
        while (items.size() > maxSize) {
            items.remove(items.size() - 1);
        }
    }

    public List<String> items() {
        return Collections.unmodifiableList(new ArrayList<>(items));
    }

    public void clear() {
        items.clear();
    }
}
