package com.example.pharmacy;

import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.*;

/** Shared assertions for the test suite. */
public final class TestAssertions {

    private TestAssertions() {
    }

    /**
     * The service must fail with its own "not found" RuntimeException.
     * assertThrows(RuntimeException.class, ...) alone is too weak: a
     * NullPointerException is a RuntimeException too, so a bug that returns
     * null instead of throwing would still pass (PiTest showed it).
     */
    public static RuntimeException assertNotFound(String what, Executable call) {
        RuntimeException e = assertThrows(RuntimeException.class, call);
        assertEquals(RuntimeException.class, e.getClass(), "unexpected exception type: " + e);
        assertTrue(e.getMessage().startsWith(what + " not found"), e.getMessage());
        return e;
    }
}
