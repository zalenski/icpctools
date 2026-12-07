package audiolab;

/**
 * Picks a capture encoding wide enough that boosting a quiet BlackHole signal does not
 * bring up quantization noise. 32-bit is preferred, then 24-bit, then 16-bit.
 * The 16-bit fallback is used even when the probe reports that nothing is supported.
 */
public final class CaptureEncoding {
    private static final PcmEncoding[] WIDER = {PcmEncoding.S32LE, PcmEncoding.S24LE};

    /**
     * Whether a line can capture one encoding. Tests supply this so they never open a device.
     */
    public interface Support {
        boolean supports(PcmEncoding encoding);
    }

    private CaptureEncoding() {
    }

    public static PcmEncoding choose(Support support) {
        if (support == null) {
            throw new IllegalArgumentException("support");
        }
        for (int i = 0; i < WIDER.length; i++) {
            if (support.supports(WIDER[i])) {
                return WIDER[i];
            }
        }
        return PcmEncoding.S16LE;
    }
}
