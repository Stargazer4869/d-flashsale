package com.example.flashsale.redis;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class KeyEncoding {

    private KeyEncoding() {
    }

    public static String encode(String value) {
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    public static String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
