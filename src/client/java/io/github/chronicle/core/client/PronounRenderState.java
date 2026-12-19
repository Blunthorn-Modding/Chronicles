package io.github.chronicle.core.client;

/** A frame-local public field, copied before rendering rather than reading a live entity. */
public interface PronounRenderState {
    String chronicle$pronouns();
    void chronicle$pronouns(String value);
}
