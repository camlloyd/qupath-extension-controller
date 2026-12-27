package qupath.ext.controller.input;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class TestHidDevice {

    @Test
    void reportIdPrecedesPayload() {
        assertArrayEquals(new byte[]{0x02, 5, 6}, HidDevice.frame(new byte[]{5, 6}, (byte) 0x02));
    }

    @Test
    @EnabledOnOs({OS.MAC, OS.WINDOWS})
    void bundledLibraryListsDevices() {
        for (var device : HidDevice.listAttached())
            assertNotNull(device.getPath());
    }
}
