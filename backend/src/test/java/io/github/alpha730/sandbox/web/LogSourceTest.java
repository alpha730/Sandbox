package io.github.alpha730.sandbox.web;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LogSourceTest {

    @Test
    void aSourceIsNamedAfterItsFolder() {
        final LogSource s = LogSource.of("cpp", Path.of("C:", "Sandbox", "logs"));
        assertEquals("cpp", s.origin());
        assertEquals("logs", s.name());
        assertEquals("logs-2", s.named("logs-2").name());
        assertEquals("my_logs", LogSource.of("jp", Path.of("my logs")).name());
    }

    @Test
    void originAndNameAreChecked() {
        assertThrows(IllegalArgumentException.class, () -> new LogSource("python", "logs", Path.of("logs")));
        assertThrows(IllegalArgumentException.class, () -> new LogSource("jp", "a/b", Path.of("logs")));
        assertThrows(IllegalArgumentException.class, () -> new LogSource("jp", "", Path.of("logs")));
    }
}
