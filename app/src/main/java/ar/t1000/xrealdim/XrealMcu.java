package ar.t1000.xrealdim;

import android.content.Context;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.SystemClock;

import java.util.zip.CRC32;

/**
 * Microcontrolador (MCU) de los XREAL Air 2 Pro por USB HID, interfaz 4.
 *
 * Paquete (formato de xrealInterfaceLibrary):
 *   [0] 0xFD | [1..4] CRC32 LE de los bytes [5 .. 5+len) | [5..6] len = 17 + n (LE)
 *   [7..14] marca de tiempo (0) | [15..16] msgid LE | [17..21] reservado | [22..] datos (n bytes)
 * La respuesta trae el mismo msgid, datos[0] = estado (0 = bien) y luego el valor.
 *
 * Comandos del dimmer, sacados del firmware MCU 09.1.00.180 (Air 2 / Air 2 Pro):
 *   0xB0 leer cantidad de niveles, 0xB1 leer nivel actual, 0xB2 fijar nivel (1 byte, menor que la cantidad).
 * Brillo de la imagen (mismo firmware): 0x03 leer, 0x04 fijar (1 byte, 0..8; el firmware recorta a 8 lo que pase de 8).
 * Datos: 0x15 número de serie (10 bytes guardados en el MCU), 0x26 versión del firmware (texto).
 * Temperatura: no se pide; el firmware la manda sola cada 20 s en los avisos 0x6C02 y 0x6C12 (2 bytes LE, °C, promedio de 4 lecturas).
 * Son dos sensores analógicos (dos canales del ADC del MCU) con calibraciones distintas; cualquiera que pase su límite
 * dispara el mismo aviso del firmware, «Left leg excess temperature»: los dos vigilan la patilla izquierda.
 * Con la primera en 53 °C o la segunda en 43 °C los lentes apagan la pantalla por calor.
 */
final class XrealMcu implements AutoCloseable {
    static final int VENDOR = 0x3318;
    static final int PRODUCT_AIR2PRO = 0x0432;
    static final int MCU_INTERFACE = 4;

    static final int MSG_EC_TOTAL = 0xB0;
    static final int MSG_EC_GET = 0xB1;
    static final int MSG_EC_SET = 0xB2;
    static final int MSG_BRIGHT_GET = 0x03;
    static final int MSG_BRIGHT_SET = 0x04;
    static final int BRIGHT_MAX = 8;
    static final int MSG_GLASS_ID = 0x15;
    static final int MSG_MCU_VERSION = 0x26;
    /** Prende (1) o apaga (0) las dos pantallas OLED; dato de 4 bytes. Sacado del firmware 09.1.00.180
     *  (despachador 0x1C874 → 0x235A8: «open oled 0x72» / «close oled 0x72»). No hay comando para leerlo. */
    static final int MSG_OLED = 0x72;
    static final int EV_TEMP1 = 0x6C02, EV_TEMP2 = 0x6C12;
    static final int NO_TEMP = Integer.MIN_VALUE;

    private static final int HEAD = 0xFD;
    private static final int PACKET = 64;
    private static final int TIMEOUT_MS = 1500;

    private final UsbDeviceConnection conn;
    private final UsbInterface intf;
    private final UsbEndpoint in, out;

    /** Último intercambio en hexadecimal, para el diagnóstico en pantalla. */
    String lastTx = "", lastRx = "";
    /** Últimas temperaturas recibidas en los avisos del firmware (NO_TEMP si todavía no llegó ninguna). */
    int temp1 = NO_TEMP, temp2 = NO_TEMP;
    String lastTemp = "";

    static UsbDevice find(UsbManager um) {
        for (UsbDevice d : um.getDeviceList().values())
            if (d.getVendorId() == VENDOR && d.getProductId() == PRODUCT_AIR2PRO) return d;
        return null;
    }

    static UsbDevice findAnyXreal(UsbManager um) {
        for (UsbDevice d : um.getDeviceList().values())
            if (d.getVendorId() == VENDOR) return d;
        return null;
    }

    XrealMcu(UsbManager um, UsbDevice dev) throws Exception {
        UsbInterface found = null;
        for (int i = 0; i < dev.getInterfaceCount(); i++) {
            UsbInterface it = dev.getInterface(i);
            if (it.getId() == MCU_INTERFACE && it.getInterfaceClass() == UsbConstants.USB_CLASS_HID) { found = it; break; }
        }
        if (found == null) throw new Exception("No se encontró la interfaz de control (MCU) de los lentes");
        UsbEndpoint ein = null, eout = null;
        for (int i = 0; i < found.getEndpointCount(); i++) {
            UsbEndpoint e = found.getEndpoint(i);
            if (e.getType() != UsbConstants.USB_ENDPOINT_XFER_INT) continue;
            if (e.getDirection() == UsbConstants.USB_DIR_IN) ein = e; else eout = e;
        }
        if (ein == null) throw new Exception("La interfaz de control no tiene punto de lectura");
        UsbDeviceConnection c = um.openDevice(dev);
        if (c == null) throw new Exception("Sin permiso para usar los lentes");
        if (!c.claimInterface(found, true)) { c.close(); throw new Exception("No se pudo tomar la interfaz de control"); }
        conn = c; intf = found; in = ein; out = eout;
    }

    @Override public void close() {
        try { conn.releaseInterface(intf); } catch (Exception ignored) {}
        conn.close();
    }

    int ecTotal() throws Exception { return request(MSG_EC_TOTAL, new byte[0])[0] & 0xFF; }

    int ecLevel() throws Exception { return request(MSG_EC_GET, new byte[0])[0] & 0xFF; }

    void setEcLevel(int level) throws Exception { request(MSG_EC_SET, new byte[] { (byte) level }); }

    int brightness() throws Exception { return request(MSG_BRIGHT_GET, new byte[0])[0] & 0xFF; }

    void setBrightness(int value) throws Exception { request(MSG_BRIGHT_SET, new byte[] { (byte) value }); }

    void setScreen(boolean on) throws Exception { request(MSG_OLED, new byte[] { (byte) (on ? 1 : 0), 0, 0, 0 }); }

    String glassId() throws Exception {
        byte[] b = request(MSG_GLASS_ID, new byte[0]);
        return printable(b) ? new String(b, "US-ASCII").trim() : hex(b, b.length);
    }

    String mcuVersion() throws Exception {
        byte[] b = request(MSG_MCU_VERSION, new byte[0]);
        int n = 0;
        while (n < b.length && b[n] != 0) n++;
        return new String(b, 0, n, "US-ASCII").trim();
    }

    /** Escucha los avisos de los lentes hasta tener las dos temperaturas o agotar el tiempo. */
    void listenTemps(int ms) {
        byte[] r = new byte[PACKET];
        long end = SystemClock.elapsedRealtime() + ms;
        while ((temp1 == NO_TEMP || temp2 == NO_TEMP) && SystemClock.elapsedRealtime() < end) {
            int n = conn.bulkTransfer(in, r, r.length, 300);
            if (n >= 22) event(r, n);
        }
    }

    /** Toma las temperaturas de los avisos sueltos que llegan mientras se espera otra respuesta. */
    private void event(byte[] r, int n) {
        if ((r[0] & 0xFF) != HEAD) return;
        int id = (r[15] & 0xFF) | (r[16] & 0xFF) << 8;
        if (id != EV_TEMP1 && id != EV_TEMP2) return;
        int dl = ((r[5] & 0xFF) | (r[6] & 0xFF) << 8) - 17;
        int at = dl >= 3 ? 23 : 22; // con o sin byte de estado delante
        if (at + 2 > n) return;
        int t = (short) ((r[at] & 0xFF) | (r[at + 1] & 0xFF) << 8);
        if (id == EV_TEMP1) temp1 = t; else temp2 = t;
        lastTemp = hex(r, Math.min(n, 22 + Math.max(dl, 0)));
    }

    private static boolean printable(byte[] b) {
        for (byte x : b) if (x != 0 && (x < 0x20 || x > 0x7E)) return false;
        return true;
    }

    /** Envía un comando y devuelve los datos de la respuesta (sin el byte de estado). */
    synchronized byte[] request(int msgid, byte[] data) throws Exception {
        drain();
        byte[] p = build(msgid, data);
        lastTx = hex(p, 22 + data.length);
        int sent;
        if (out != null) sent = conn.bulkTransfer(out, p, p.length, TIMEOUT_MS);
        else sent = conn.controlTransfer(0x21, 0x09, 0x0200, intf.getId(), p, p.length, TIMEOUT_MS); // SET_REPORT (salida)
        if (sent < 0) throw new Exception("No se pudo enviar el comando 0x" + Integer.toHexString(msgid));

        byte[] r = new byte[PACKET];
        long end = SystemClock.elapsedRealtime() + TIMEOUT_MS;
        while (SystemClock.elapsedRealtime() < end) {
            int n = conn.bulkTransfer(in, r, r.length, 300);
            if (n < 22 || (r[0] & 0xFF) != HEAD) continue;
            int id = (r[15] & 0xFF) | (r[16] & 0xFF) << 8;
            if (id != msgid) { event(r, n); continue; } // avisos sueltos de los lentes (botones, temperatura)
            lastRx = hex(r, n);
            int len = (r[5] & 0xFF) | (r[6] & 0xFF) << 8;
            int status = r[22] & 0xFF;
            if (status != 0) throw new Exception("Los lentes rechazaron el comando 0x" + Integer.toHexString(msgid) + " (estado " + status + ")");
            int dl = Math.max(0, Math.min(len - 18, n - 23));
            byte[] res = new byte[Math.max(dl, 1)];
            System.arraycopy(r, 23, res, 0, dl);
            return res;
        }
        throw new Exception("Los lentes no respondieron al comando 0x" + Integer.toHexString(msgid));
    }

    private void drain() {
        byte[] r = new byte[PACKET];
        for (int i = 0; i < 16; i++) {
            int n = conn.bulkTransfer(in, r, r.length, 5);
            if (n <= 0) break;
            if (n >= 22) event(r, n);
        }
    }

    static byte[] build(int msgid, byte[] data) {
        byte[] p = new byte[PACKET];
        int len = 17 + data.length;
        p[0] = (byte) HEAD;
        p[5] = (byte) len; p[6] = (byte) (len >> 8);
        p[15] = (byte) msgid; p[16] = (byte) (msgid >> 8);
        System.arraycopy(data, 0, p, 22, data.length);
        CRC32 crc = new CRC32();
        crc.update(p, 5, len);
        long c = crc.getValue();
        for (int i = 0; i < 4; i++) p[1 + i] = (byte) (c >> (8 * i));
        return p;
    }

    static String hex(byte[] b, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n && i < b.length; i++) sb.append(String.format("%02X ", b[i]));
        return sb.toString().trim();
    }
}
