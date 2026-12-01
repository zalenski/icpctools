package org.icpc.tools.photoimporter;

/**
 * A photo listed by a {@link PhotoSource}, before it is stored on disk.
 */
public record Photo(String id, String title, String owner, String license, String originalUrl) {
}
