package qupath.ext.controller.input;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestXbox360Driver {

    private final Xbox360Driver driver = new Xbox360Driver();

    private static byte[] neutral() {
        var report = new byte[20];
        report[1] = 0x14;
        return report;
    }

    private static void stick(byte[] report, int index, int value) {
        report[index] = (byte) value;
        report[index + 1] = (byte) (value >> 8);
    }

    private Map<String, Float> parse(byte[] report) {
        return driver.parseReport(report, report.length);
    }

    private static Set<String> active(Map<String, Float> values) {
        return values.entrySet().stream().filter(e -> e.getValue() != 0f)
                .map(e -> e.getKey().substring("xbox360.".length())).collect(Collectors.toSet());
    }

    @Test
    void neutralReportCoversEveryInputAndActivatesNone() {
        var values = parse(neutral());
        assertEquals(driver.inputs().stream().map(ControllerInput::id).collect(Collectors.toSet()), values.keySet());
        assertEquals(Set.of(), active(values));
    }

    @ParameterizedTest
    @CsvSource({
            "2,0x01,dpad_up", "2,0x02,dpad_down", "2,0x04,dpad_left", "2,0x08,dpad_right",
            "2,0x10,start", "2,0x20,back", "2,0x40,ls", "2,0x80,rs",
            "3,0x01,lb", "3,0x02,rb", "3,0x04,guide",
            "3,0x10,a", "3,0x20,b", "3,0x40,x", "3,0x80,y"})
    void eachButtonActivatesOnlyItself(int index, String bits, String expected) {
        var report = neutral();
        report[index] = Integer.decode(bits).byteValue();
        assertEquals(Set.of(expected), active(parse(report)));
    }

    @Test
    void triggersPressAtHalfTravel() {
        var report = neutral();
        report[4] = 127;
        report[5] = (byte) 128;
        var values = parse(report);
        assertEquals(Set.of("lt_axis", "rt_axis", "rt"), active(values));
        assertEquals(127 / 255f, values.get("xbox360.lt_axis"), 1e-6);
        assertEquals(128 / 255f, values.get("xbox360.rt_axis"), 1e-6);
    }

    @Test
    void sticksUseTheirOwnBytesAndInvertY() {
        var report = neutral();
        stick(report, 6, -32768);
        stick(report, 12, -32768);
        var values = parse(report);
        assertEquals(Set.of("left_x", "right_y"), active(values));
        assertEquals(-1f, values.get("xbox360.left_x"), 1e-6);
        assertEquals(1f, values.get("xbox360.right_y"), 1e-6);
    }

    @Test
    void stickDeadzoneIsRemovedAndTheRestRescaled() {
        var report = neutral();
        stick(report, 8, 6000);
        assertEquals(0f, parse(report).get("xbox360.left_y"));
        stick(report, 8, 16384);
        assertEquals(-(0.5 - 0.2) / 0.8, parse(report).get("xbox360.left_y"), 1e-6);
    }

    @Test
    void invalidReportsAreIgnored() {
        assertTrue(driver.parseReport(neutral(), 13).isEmpty());
        var report = neutral();
        report[0] = 1;
        assertTrue(parse(report).isEmpty());
        report = neutral();
        report[1] = 0x13;
        assertTrue(parse(report).isEmpty());
    }
}
