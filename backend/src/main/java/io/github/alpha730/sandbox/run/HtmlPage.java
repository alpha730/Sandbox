package io.github.alpha730.sandbox.run;

import java.nio.file.Path;
import java.util.List;

/**
 * Builds one self-contained HTML page (inline CSS, no scripts, no external files) by plain string
 * generation. Every text that came from a log goes through {@link #escape}. Port of the C++
 * {@code HtmlPage}; the page bytes are the same.
 */
public final class HtmlPage {

    private static final String CSS = """

            :root { --bg:#ffffff; --fg:#1d232a; --muted:#5b6670; --line:#d9dee3; --card:#f6f8fa;
                    --inject:#fff1d6; --inject-b:#d48a00; --reach:#ffe3e3; --reach-b:#c62828;
                    --block:#e3f2e5; --block-b:#2e7d32; --filter:#e6efff; --filter-b:#1e5bc6;
                    --decision:#f1f3f5; --decision-b:#8a96a3; --follow:#f3e8ff; --follow-b:#7b3fc4; }
            @media (prefers-color-scheme: dark) {
              :root { --bg:#14181c; --fg:#e4e8ec; --muted:#9aa5b0; --line:#2c343c; --card:#1b2127;
                      --inject:#3a2c10; --reach:#3d1a1a; --block:#17311b; --filter:#16243d; --decision:#20262c; --follow:#2a1d3b; }
            }
            * { box-sizing: border-box; }
            body { margin: 0; padding: 24px 16px 48px; background: var(--bg); color: var(--fg);
                   font: 14px/1.5 system-ui, -apple-system, "Segoe UI", sans-serif; }
            main { max-width: 1200px; margin: 0 auto; }
            h1 { font-size: 22px; margin: 0 0 4px; } h2 { font-size: 17px; margin: 28px 0 8px; } h3 { font-size: 15px; margin: 16px 0 6px; }
            p.muted, .muted { color: var(--muted); }
            table { border-collapse: collapse; width: 100%; margin: 8px 0 16px; font-variant-numeric: tabular-nums; }
            th, td { border-bottom: 1px solid var(--line); padding: 5px 8px; text-align: left; vertical-align: top; }
            th { background: var(--card); font-weight: 600; }
            .scroll { overflow-x: auto; }
            .yes { color: var(--reach-b); font-weight: 600; } .no { color: var(--block-b); }
            .step { border-left: 4px solid var(--line); background: var(--card); margin: 6px 0; padding: 6px 10px; border-radius: 4px; }
            .step .head { display: flex; gap: 10px; flex-wrap: wrap; align-items: baseline; }
            .step .type { font-weight: 600; } .step .time { color: var(--muted); font-size: 12px; }
            .step .badge { font-size: 12px; font-weight: 700; padding: 0 6px; border-radius: 3px; border: 1px solid currentColor; }
            .step pre { white-space: pre-wrap; word-break: break-word; margin: 4px 0 0; font: 12px/1.45 ui-monospace, Consolas, monospace; }
            .m-inject { border-color: var(--inject-b); background: var(--inject); } .m-inject .badge { color: var(--inject-b); }
            .m-reach { border-color: var(--reach-b); background: var(--reach); } .m-reach .badge { color: var(--reach-b); }
            .m-block { border-color: var(--block-b); background: var(--block); } .m-block .badge { color: var(--block-b); }
            .m-filter { border-color: var(--filter-b); background: var(--filter); } .m-filter .badge { color: var(--filter-b); }
            .m-decision { border-color: var(--decision-b); background: var(--decision); } .m-decision .badge { color: var(--decision-b); }
            .m-follow { border-color: var(--follow-b); background: var(--follow); } .m-follow .badge { color: var(--follow-b); }
            .m-loop { border-color: var(--reach-b); } .m-final { border-color: var(--fg); }
            .cols { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
            @media (max-width: 800px) { .cols { grid-template-columns: 1fr; } }
            .legend span { display: inline-block; margin-right: 12px; }
            """;

    private final String title;
    private final StringBuilder body = new StringBuilder();

    public HtmlPage(String title) {
        this.title = title;
    }

    public static String escape(String text) {
        final StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** The first {@code max} UTF-8 bytes (as the C++ std::string), plus how many more there were. */
    public static String truncate(String text, int max) {
        final int size = Utf8Bytes.length(text);
        return size <= max ? text : Utf8Bytes.prefix(text, max) + " ... [" + (size - max) + " more characters]";
    }

    /** A table; cells are already HTML (escape text cells first). */
    public static String table(List<String> header, List<List<String>> rows) {
        return table(header, rows, "");
    }

    public static String table(List<String> header, List<List<String>> rows, String cssClass) {
        final StringBuilder out = new StringBuilder("<div class=\"scroll\"><table")
                .append(cssClass.isEmpty() ? "" : " class=\"" + cssClass + "\"").append("><thead><tr>");
        for (String h : header) {
            out.append("<th>").append(h).append("</th>");
        }
        out.append("</tr></thead><tbody>");
        for (List<String> r : rows) {
            out.append("<tr>");
            for (String c : r) {
                out.append("<td>").append(c).append("</td>");
            }
            out.append("</tr>");
        }
        return out.append("</tbody></table></div>").toString();
    }

    public void add(String html) {
        body.append(html);
    }

    public void heading(String text) {
        heading(text, 2);
    }

    public void heading(String text, int level) {
        final String tag = "h" + level;
        body.append('<').append(tag).append('>').append(escape(text)).append("</").append(tag).append('>');
    }

    /** Escaped. */
    public void paragraph(String text) {
        body.append("<p>").append(escape(text)).append("</p>");
    }

    public String str() {
        return "<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>" + escape(title)
                + "</title><style>" + CSS + "</style></head><body><main>" + body + "</main></body></html>\n";
    }

    /** Creates parent folders. */
    public void writeFile(Path path) {
        TextFiles.write(path, str());
    }
}
