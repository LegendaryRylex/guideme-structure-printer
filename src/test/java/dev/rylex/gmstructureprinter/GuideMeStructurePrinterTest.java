package dev.rylex.gmstructureprinter;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GuideMeStructurePrinterTest {
    @Test
    void modIdIsValid() {
        assertTrue(GuideMeStructurePrinter.MOD_ID.matches("[a-z][a-z0-9_]{1,63}"));
    }
}
