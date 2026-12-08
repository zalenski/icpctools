package audiolab;

import com.sun.jna.Function;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;

/**
 * One App Nap activity, via the JNA already shipped with the other tools.
 * The token is retained until {@link AppNap.Activity#end()}.
 */
final class MacActivities {
    private static final String REASON = "audio-lab playback";

    private MacActivities() {
    }

    static AppNap.Activity begin() {
        NativeLibrary objc = NativeLibrary.getInstance("objc");
        Function classes = objc.getFunction("objc_getClass");
        Function selectors = objc.getFunction("sel_registerName");
        Function send = objc.getFunction("objc_msgSend");
        Pointer stringClass = pointer(classes.invoke(Pointer.class, new Object[] {"NSString"}));
        Pointer infoClass = pointer(classes.invoke(Pointer.class, new Object[] {"NSProcessInfo"}));
        if (stringClass == null || infoClass == null) {
            return null;
        }
        Pointer reason = pointer(send.invoke(Pointer.class, new Object[] {
                stringClass,
                selectors.invoke(Pointer.class, new Object[] {"stringWithUTF8String:"}),
                REASON
        }));
        Pointer info = pointer(send.invoke(Pointer.class, new Object[] {
                infoClass,
                selectors.invoke(Pointer.class, new Object[] {"processInfo"})
        }));
        if (reason == null || info == null) {
            return null;
        }
        Pointer token = pointer(send.invoke(Pointer.class, new Object[] {
                info,
                selectors.invoke(Pointer.class, new Object[] {"beginActivityWithOptions:reason:"}),
                Long.valueOf(AppNap.OPTIONS),
                reason
        }));
        if (token == null) {
            return null;
        }
        Pointer retained = pointer(send.invoke(Pointer.class, new Object[] {
                token,
                selectors.invoke(Pointer.class, new Object[] {"retain"})
        }));
        if (retained == null) {
            retained = token;
        }
        Pointer held = retained;
        return () -> {
            send.invoke(Pointer.class, new Object[] {
                    info,
                    selectors.invoke(Pointer.class, new Object[] {"endActivity:"}),
                    held
            });
            send.invoke(Pointer.class, new Object[] {
                    held,
                    selectors.invoke(Pointer.class, new Object[] {"release"})
            });
        };
    }

    private static Pointer pointer(Object value) {
        if (!(value instanceof Pointer)) {
            return null;
        }
        Pointer pointer = (Pointer) value;
        if (Pointer.NULL.equals(pointer)) {
            return null;
        }
        return pointer;
    }
}
