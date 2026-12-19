package io.github.chronicle.core.client;

/**
 * A companion-owned Game setup screen which is displayed from the Chronicle
 * operator menu. Core keeps the parent menu authoritative while this child is
 * open, rather than treating a response as permission to replace the child.
 */
public interface CompanionSetupScreen {
    CoreMenuScreen parentMenu();
}
