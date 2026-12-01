package org.icpc.tools.photoimporter;

import java.net.URI;

/** A source image and its desired filename on CDS. */
public record Photo(String name, URI source) { }
