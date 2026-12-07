package audiolab;

/**
 * Puts the system output back where it was. Window close and the shutdown hook can both call
 * {@link #restore()}; the device is set once, and a failed set can be retried.
 */
public final class OutputRestore {
    private final SystemAudioDevices devices;
    private final String original;
    private boolean restored;

    public OutputRestore(SystemAudioDevices devices, String original) {
        if (devices == null) {
            throw new IllegalArgumentException("devices");
        }
        this.devices = devices;
        this.original = PlaybackDevices.requireSpeakers(original);
    }

    public String original() {
        return original;
    }

    public void restore() {
        synchronized (this) {
            if (restored) {
                return;
            }
            devices.setOutput(original);
            restored = true;
        }
    }

    public boolean restored() {
        synchronized (this) {
            return restored;
        }
    }
}
