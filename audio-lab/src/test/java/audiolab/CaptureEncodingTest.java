package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class CaptureEncodingTest {
    @Test
    public void prefers32Then24Then16() {
        assertEquals(PcmEncoding.S32LE, CaptureEncoding.choose(encoding -> {
            return true;
        }));
        assertEquals(PcmEncoding.S24LE, CaptureEncoding.choose(encoding -> {
            return encoding == PcmEncoding.S24LE;
        }));
        assertEquals(PcmEncoding.S16LE, CaptureEncoding.choose(encoding -> {
            return encoding == PcmEncoding.S16LE;
        }));
        assertEquals(PcmEncoding.S16LE, CaptureEncoding.choose(encoding -> {
            return false;
        }));
    }

    @Test
    public void aNullProbeIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> {
            CaptureEncoding.choose(null);
        });
    }
}
