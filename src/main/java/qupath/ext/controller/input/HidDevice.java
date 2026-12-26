package qupath.ext.controller.input;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;

import java.util.ArrayList;
import java.util.List;

/** A HID device, accessed through the native hidapi library. */
public final class HidDevice {

    private final String path;
    private final int vendorId;
    private final int productId;
    private final String product;
    private final int usagePage;
    private final int usage;
    private volatile Pointer handle;

    private HidDevice(DeviceInfo info) {
        // C unsigned shorts arrive as signed Java shorts
        path = info.path;
        vendorId = info.vendor_id & 0xffff;
        productId = info.product_id & 0xffff;
        product = info.product_string == null ? null : info.product_string.toString();
        usagePage = info.usage_page & 0xffff;
        usage = info.usage & 0xffff;
    }

    /** List every attached HID device. */
    static List<HidDevice> listAttached() {
        var devices = new ArrayList<HidDevice>();
        var first = HidApi.INSTANCE.hid_enumerate((short) 0, (short) 0);
        if (first == null)
            return devices;
        try {
            for (var next = first; next != null; ) {
                var info = new DeviceInfo(next);
                devices.add(new HidDevice(info));
                next = info.next;
            }
        } finally {
            HidApi.INSTANCE.hid_free_enumeration(first);
        }
        return devices;
    }

    public String getPath()    { return path; }
    public int getVendorId()   { return vendorId; }
    public int getProductId()  { return productId; }
    public String getProduct() { return product; }
    public int getUsagePage()  { return usagePage; }
    public int getUsage()      { return usage; }
    public boolean isOpen()    { return handle != null; }

    boolean open() {
        handle = HidApi.INSTANCE.hid_open_path(path);
        return handle != null;
    }

    /** Must not be called while another thread is reading from or writing to this device. */
    void close() {
        var open = handle;
        handle = null;
        if (open != null)
            HidApi.INSTANCE.hid_close(open);
    }

    /** Returns the number of bytes read, 0 on timeout or -1 on error. */
    int read(byte[] buffer, int timeoutMillis) {
        var open = handle;
        return open == null ? -1 : HidApi.INSTANCE.hid_read_timeout(open, buffer, buffer.length, timeoutMillis);
    }

    /** Returns the number of bytes written, or -1 on error. */
    int write(byte[] payload, byte reportId) {
        var open = handle;
        if (open == null)
            return -1;
        var report = frame(payload, reportId);
        return HidApi.INSTANCE.hid_write(open, report, report.length);
    }

    /** hidapi expects the report ID as the first byte, ahead of the payload. */
    static byte[] frame(byte[] payload, byte reportId) {
        var report = new byte[payload.length + 1];
        report[0] = reportId;
        System.arraycopy(payload, 0, report, 1, payload.length);
        return report;
    }

    /** The last error for this device, or for the failed open if it is not open. */
    String getLastErrorMessage() {
        var message = HidApi.INSTANCE.hid_error(handle);
        return message == null ? null : message.toString();
    }

    // size_t parameters are declared as long because QuPath only runs on 64-bit platforms
    private interface HidApi extends Library {

        // Linux libraries are not bundled: distributions install the hidraw backend under this name
        HidApi INSTANCE = load(Platform.isLinux() ? "hidapi-hidraw" : "hidapi");

        private static HidApi load(String name) {
            var api = Native.load(name, HidApi.class);
            if (api.hid_init() != 0)
                throw new IllegalStateException("hidapi failed to initialise");
            return api;
        }

        int hid_init();
        Pointer hid_enumerate(short vendorId, short productId);
        void hid_free_enumeration(Pointer devices);
        Pointer hid_open_path(String path);
        void hid_close(Pointer device);
        int hid_read_timeout(Pointer device, byte[] data, long length, int milliseconds);
        int hid_write(Pointer device, byte[] data, long length);
        WString hid_error(Pointer device);
    }

    /** Leading fields of hid_device_info. The later bus_type field is not needed. */
    @Structure.FieldOrder({"path", "vendor_id", "product_id", "serial_number", "release_number",
            "manufacturer_string", "product_string", "usage_page", "usage", "interface_number", "next"})
    public static final class DeviceInfo extends Structure {
        public String path;
        public short vendor_id;
        public short product_id;
        public WString serial_number;
        public short release_number;
        public WString manufacturer_string;
        public WString product_string;
        public short usage_page;
        public short usage;
        public int interface_number;
        public Pointer next;

        DeviceInfo(Pointer pointer) {
            super(pointer);
            read();
        }
    }
}
