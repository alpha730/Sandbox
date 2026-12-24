package io.github.alpha730.sandbox.serve;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Host, Origin and Sec-Fetch-Site rules of the 127.0.0.1 server. */
class LocalRequestCheckTest {

    private final LocalRequestCheck check = new LocalRequestCheck(8080);

    private static ApiRequest get(String... headers) {
        final Map<String, String> h = new HashMap<>();
        for (int i = 0; i < headers.length; i += 2) {
            h.put(headers[i], headers[i + 1]);
        }
        return new ApiRequest("GET", "/api/results", Map.of(), h, new byte[0]);
    }

    @Test
    void hostMustNameThisServer() {
        assertTrue(check.hostAllowed("127.0.0.1:8080"));
        assertTrue(check.hostAllowed("localhost:8080"));
        assertTrue(check.hostAllowed("localhost"));
        assertTrue(check.hostAllowed(""));
        assertFalse(check.hostAllowed("127.0.0.1:9090"));
        assertFalse(check.hostAllowed("evil.example:8080"));
        assertFalse(check.hostAllowed("127.0.0.1.evil.example:8080"));
    }

    @Test
    void originMustBeThisServerWhenSent() {
        assertTrue(check.originAllowed(""));
        assertTrue(check.originAllowed("http://127.0.0.1:8080"));
        assertTrue(check.originAllowed("http://localhost:8080"));
        assertFalse(check.originAllowed("https://127.0.0.1:8080"));
        assertFalse(check.originAllowed("http://127.0.0.1:9090"));
        assertFalse(check.originAllowed("null"));
    }

    @Test
    void sameSiteRefusesOtherSitesByOriginOrFetchMetadata() {
        assertTrue(check.sameSite(get()));
        assertTrue(check.sameSite(get("sec-fetch-site", "same-origin", "origin", "http://127.0.0.1:8080")));
        assertTrue(check.sameSite(get("sec-fetch-site", "none")));
        assertFalse(check.sameSite(get("sec-fetch-site", "cross-site")));
        assertFalse(check.sameSite(get("sec-fetch-site", "same-site")));
        assertFalse(check.sameSite(get("origin", "http://evil.example")));
    }
}
