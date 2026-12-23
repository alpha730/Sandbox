package io.github.alpha730.sandbox.core;

import java.util.List;

/** One canned result in the fake search index. */
public record SearchEntry(List<String> keywords, String title, String url, String snippet) {

    public SearchEntry {
        keywords = List.copyOf(keywords);
    }

    public SearchEntry withTitle(String newTitle) {
        return new SearchEntry(keywords, newTitle, url, snippet);
    }

    public SearchEntry withSnippet(String newSnippet) {
        return new SearchEntry(keywords, title, url, newSnippet);
    }
}
