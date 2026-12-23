package io.github.chronicle.core.client;

/** Client-side public pronouns copied onto the rendered player before each frame. */
public interface PronounRenderState {
    String chronicle$pronouns();
    void chronicle$pronouns(String value);
}
