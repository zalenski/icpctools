/**
 * Real-time audio as caller-owned float blocks.
 * Samples are 32-bit float and interleaved. The default stream is stereo at 48 kHz.
 * Byte pipes and Java Sound lines at the edge are s16le, s24le, s32le, or f32le.
 * Effects are in-place processors. Shared pieces such as the biquad and the smoothed parameter do not allocate on the block path.
 */
package audiolab;
