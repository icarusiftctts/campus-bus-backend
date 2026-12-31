package com.campusbus.util;

/** Reads signing keys from the environment and refuses to start without them. */
final class Secrets {

    private static final int MIN_LENGTH = 32; // HMAC-SHA256 needs at least 256 bits

    private Secrets() {
    }

    static String require(String name) {
        String value = System.getenv(name);
        if (value == null || value.length() < MIN_LENGTH) {
            throw new IllegalStateException(name + " must be set to at least " + MIN_LENGTH + " characters");
        }
        return value;
    }
}
