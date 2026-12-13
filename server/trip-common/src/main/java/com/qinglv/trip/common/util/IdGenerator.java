package com.qinglv.trip.common.util;

import java.util.concurrent.atomic.AtomicLong;

public final class IdGenerator {
    private static final long EPOCH = 1735689600000L; // 2025-01-01T00:00:00Z
    private static final AtomicLong SEQUENCE = new AtomicLong(0);

    private IdGenerator() {
    }

    public static long nextId() {
        long timestamp = Math.max(System.currentTimeMillis() - EPOCH, 1L);
        long seq = SEQUENCE.incrementAndGet() & 0xFFF;
        return (timestamp << 12) | seq;
    }
}
