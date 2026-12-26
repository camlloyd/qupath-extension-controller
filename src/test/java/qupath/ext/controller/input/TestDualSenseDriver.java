package qupath.ext.controller.input;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestDualSenseDriver {

    private final DualSenseDriver driver = new DualSenseDriver();

    /** USB report with sticks centred, D-pad neutral and no finger on the touch pad. */
    private static byte[] neutral() {
        var report = new byte[64];
        report[0] = 0x01;
        for (int i = 1; i <= 4; i++)
            report[i] = (byte) 128;
        report[8] = 8;
        report[33] = (byte) 0x80;
        return report;
    }

    private static void touch(byte[] report, int x, int y) {
        report[33] = 0;
        report[34] = (byte) x;
        report[35] = (byte) ((x >> 8) | ((y & 0x0f) << 4));
        report[36] = (byte) (y >> 4);
    }

    private Map<String, Float> parse(byte[] report) {
        return driver.parseReport(report, report.length);
    }

    private static Set<String> active(Map<String, Float> values) {
        return values.entrySet().stream().filter(e -> e.getValue() != 0f)
                .map(e -> e.getKey().substring("dualsense.".length())).collect(Collectors.toSet());
    }

    @Test
    void neutralReportCoversEveryInputAndActivatesNone() {
        var values = parse(neutral());
        assertEquals(driver.inputs().stream().map(ControllerInput::id).collect(Collectors.toSet()), values.keySet());
        assertEquals(Set.of(), active(values));
    }

    @ParameterizedTest
    @CsvSource({
            "8,0x18,square", "8,0x28,cross", "8,0x48,circle", "8,0x88,triangle",
            "9,0x01,l1", "9,0x02,r1", "9,0x04,l2", "9,0x08,r2",
            "9,0x10,create", "9,0x20,options", "9,0x40,l3", "9,0x80,r3",
            "10,0x01,ps", "10,0x02,touchpad", "10,0x04,mic_mute"})
    void eachButtonActivatesOnlyItself(int index, String bits, String expected) {
        var report = neutral();
        report[index] = Integer.decode(bits).byteValue();
        assertEquals(Set.of(expected), active(parse(report)));
    }

    @ParameterizedTest
    @CsvSource({"0,dpad_up", "1,dpad_up dpad_right", "2,dpad_right", "3,dpad_right dpad_down",
            "4,dpad_down", "5,dpad_down dpad_left", "6,dpad_left", "7,dpad_left dpad_up"})
    void dpadDirections(int direction, String expected) {
        var report = neutral();
        report[8] = (byte) direction;
        assertEquals(Set.of(expected.split(" ")), active(parse(report)));
    }

    @Test
    void sticksAndTriggersUseTheirOwnBytes() {
        var report = neutral();
        report[1] = (byte) 255;
        report[4] = 1;
        report[5] = (byte) 255;
        report[6] = 51;
        var values = parse(report);
        assertEquals(Set.of("left_x", "right_y", "l2_axis", "r2_axis"), active(values));
        assertEquals(1f, values.get("dualsense.left_x"), 1e-6);
        assertEquals(-1f, values.get("dualsense.right_y"), 1e-6);
        assertEquals(1f, values.get("dualsense.l2_axis"), 1e-6);
        assertEquals(0.2f, values.get("dualsense.r2_axis"), 1e-6);
    }

    @Test
    void stickDeadzoneIsRemovedAndTheRestRescaled() {
        var report = neutral();
        report[1] = (byte) (128 + 15);
        assertEquals(0f, parse(report).get("dualsense.left_x"));
        report[1] = (byte) (128 + 64);
        assertEquals((64 / 127.0 - 0.12) / 0.88, parse(report).get("dualsense.left_x"), 1e-5);
    }

    @ParameterizedTest
    @CsvSource({"639,100,touchpad_left", "640,470,touchpad_middle", "1279,471,touchpad_bottom", "1280,900,touchpad_right"})
    void touchpadPressReportsItsZone(int x, int y, String zone) {
        var report = neutral();
        touch(report, x, y);
        report[10] = 0x02;
        assertEquals(Set.of("touchpad", zone), active(parse(report)));
    }

    @Test
    void swipeReportsMovementSinceThePreviousReport() {
        var report = neutral();
        touch(report, 500, 500);
        assertEquals(Set.of(), active(parse(report)));

        touch(report, 530, 480);
        var values = parse(report);
        assertEquals(30 / 45f, values.get("dualsense.touchpad_swipe_x"), 1e-6);
        assertEquals(-20 / 45f, values.get("dualsense.touchpad_swipe_y"), 1e-6);

        touch(report, 549, 580);
        values = parse(report);
        assertEquals(0f, values.get("dualsense.touchpad_swipe_x"));
        assertEquals(1f, values.get("dualsense.touchpad_swipe_y"));
    }

    @Test
    void swipeRestartsAfterLiftingPressingOrReset() {
        var moved = neutral();
        touch(moved, 900, 900);
        var start = neutral();
        touch(start, 500, 500);
        var pressed = start.clone();
        pressed[10] = 0x02;

        parse(start);
        parse(neutral());
        assertEquals(Set.of(), active(parse(moved)));
        parse(pressed);
        assertEquals(Set.of(), active(parse(start)));
        driver.reset();
        assertEquals(Set.of(), active(parse(moved)));
    }

    @Test
    void report0x31IsShiftedByOneByte() {
        var usb = neutral();
        usb[8] = 0x28;
        var shifted = new byte[78];
        System.arraycopy(usb, 0, shifted, 1, usb.length);
        shifted[0] = 0x31;
        assertEquals(parse(usb), parse(shifted));
    }

    @Test
    void shortReportsAreHandled() {
        assertTrue(driver.parseReport(neutral(), 10).isEmpty());
        var report = neutral();
        touch(report, 100, 100);
        report[10] = 0x02;
        assertEquals(Set.of("touchpad"), active(driver.parseReport(report, 36)));
        assertEquals(Set.of("touchpad", "touchpad_left"), active(driver.parseReport(report, 37)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0x00, 0x02, 0x30})
    void unknownReportsAreIgnored(int reportId) {
        var report = neutral();
        report[0] = (byte) reportId;
        assertTrue(parse(report).isEmpty());
    }
}
