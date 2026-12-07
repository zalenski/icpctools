package audiolab;

/**
 * Shared on/off for every output's drift correction.
 * The window thread writes it. The audio thread reads it.
 */
final class DriftGate {
    private volatile boolean enabled = true;

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    boolean enabled() {
        return enabled;
    }
}
