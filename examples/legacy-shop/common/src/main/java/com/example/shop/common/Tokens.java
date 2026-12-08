package com.example.shop.common;

import java.nio.charset.StandardCharsets;

import sun.misc.BASE64Encoder;

/** Signs partner callbacks. Written before java.util.Base64 existed in this codebase. */
public final class Tokens {

    private Tokens() {
    }

    public static String encode(String value) {
        return new BASE64Encoder().encode(value.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    protected void finalize() throws Throwable {
        super.finalize();
    }
}
