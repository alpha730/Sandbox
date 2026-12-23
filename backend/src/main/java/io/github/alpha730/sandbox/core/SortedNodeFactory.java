package io.github.alpha730.sandbox.core;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.TreeMap;

/**
 * Creates JSON objects whose members are kept sorted by key (UTF-8 byte order), like
 * nlohmann::json objects in C++. Iteration order matters for parity: for example, which unknown
 * field {@code JsonField.allowOnly} reports first.
 */
public final class SortedNodeFactory extends JsonNodeFactory {

    private static final long serialVersionUID = 1L;

    public static final SortedNodeFactory INSTANCE = new SortedNodeFactory();

    private SortedNodeFactory() {
        super(false);
    }

    @Override
    public ObjectNode objectNode() {
        return new ObjectNode(this, new TreeMap<>(Utf8Order.INSTANCE));
    }
}
