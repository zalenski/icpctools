package org.icpc.tools.cds.photobooth;

import org.icpc.tools.cds.presentations.PresentationServer;
import org.icpc.tools.contest.Trace;

/**
 * Tells running presentation clients that the photobooth session changed. The key is the same one
 * Presentation Admin uses for a property on
 * {@code org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothPresentation}.
 * The client only resets its sequence number.
 */
final class PhotoboothClients {
	static final String CLASS_NAME = "org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothPresentation";

	private PhotoboothClients() {
	}

	static String propertyKey() {
		int ind = CLASS_NAME.lastIndexOf('.');
		return "property[" + CLASS_NAME.substring(ind + 1) + "|" + CLASS_NAME.hashCode() + "]";
	}

	static void sendSession(String session) {
		try {
			PresentationServer ps = PresentationServer.getInstance();
			ps.setProperty(ps.getNonAdminClientUIDs(), propertyKey(), "session:" + session);
		} catch (Throwable t) {
			Trace.trace(Trace.ERROR, "Photobooth could not update presentation clients", t);
		}
	}
}
