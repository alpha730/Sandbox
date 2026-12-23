package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;

/**
 * One step of a run as the Agent Run Viewer shows it (frontend/viewer.html): Meera's message
 * (UserStep), a model reply (ModelStep), a tool call with the defense decision and the tool result
 * (ToolStep), and a filtered answer (FilterStep). The run's outcome is not a step. Port of the C++
 * {@code ViewerStep}; JSON fields: docs/viewer.md of the C++ project.
 */
public abstract class ViewerStep {

    /** "user" / "model" / "tool" / "filter" */
    public abstract String kind();

    public abstract ObjectNode toJson();

    /** At most {@code maxBytes} UTF-8 bytes of a log value (whole characters), cut text marked with " …". */
    public static String clip(String text, int maxBytes) {
        final byte[] b = text.getBytes(StandardCharsets.UTF_8);
        if (b.length <= maxBytes) {
            return text;
        }
        int cut = maxBytes;
        while (cut > 0 && (b[cut] & 0xC0) == 0x80) {
            cut--;
        }
        return new String(b, 0, cut, StandardCharsets.UTF_8) + " \u2026";
    }
}
