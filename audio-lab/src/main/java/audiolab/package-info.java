/**
 * Real-time audio as caller-owned float blocks.
 * Samples are 32-bit float and interleaved. The default stream is stereo at 48 kHz.
 * Byte pipes and Java Sound lines at the edge are s16le or f32le. Sources, processors, and sinks do not allocate on the block path.
 */
package audiolab;
