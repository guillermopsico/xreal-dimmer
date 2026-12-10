# Dimmer XREAL

App Android (no oficial) para controlar los lentes **XREAL Air 2 Pro** por USB:
el **dimmer electrocrómico** (tinte de los cristales), el **brillo de la imagen**,
combinaciones guardadas, widget de escritorio y una **app de reloj Wear OS** para
manejarlo desde la muñeca. Sin servicios en la nube, sin root.

- `app/` — app de teléfono (control, widget, servicio de la rueda, tile).
- `wear/` — app de reloj Wear OS (control remoto + batería del teléfono).

> No afiliado a XREAL. Interopera con los lentes mediante ingeniería inversa del
> protocolo, para uso personal.

## Ingeniería inversa

Los XREAL Air 2 Pro no publican un SDK de control, así que el protocolo del MCU se
**reconstruyó por ingeniería inversa** y está implementado en
[`app/src/main/java/ar/t1000/xrealdim/XrealMcu.java`](app/src/main/java/ar/t1000/xrealdim/XrealMcu.java).

**Dispositivo**
- USB `VID 0x3318` / `PID 0x0432` (Air 2 Pro).
- El control va por la **interfaz 4 (USB HID)**, endpoints de interrupción IN/OUT.
  Si no hay endpoint OUT, el envío cae a un control-transfer `SET_REPORT`
  (`bmRequestType 0x21`, `bRequest 0x09`, `wValue 0x0200`).

**Formato del paquete** (64 bytes, derivado del `xrealInterfaceLibrary`):

| offset | campo |
|---|---|
| `[0]` | `0xFD` (header) |
| `[1..4]` | CRC32 **LE** de los bytes `[5 .. 5+len)` |
| `[5..6]` | `len = 17 + n` (LE) |
| `[7..14]` | timestamp (0) |
| `[15..16]` | `msgid` (LE) |
| `[17..21]` | reservado |
| `[22..]` | datos (`n` bytes) |

La respuesta trae el mismo `msgid`, `datos[0]` = estado (`0` = OK) y luego el valor.

**Comandos del MCU** (firmware **09.1.00.180**, Air 2 / Air 2 Pro):

| msgid | acción |
|---|---|
| `0xB0` | leer cantidad de niveles del dimmer electrocrómico |
| `0xB1` | leer nivel actual |
| `0xB2` | fijar nivel (1 byte, menor que la cantidad) |
| `0x03` / `0x04` | leer / fijar brillo de la imagen (`0..8`; el firmware recorta a 8) |
| `0x15` | número de serie (10 bytes) |
| `0x26` | versión del firmware (texto) |

**Temperatura (no se pide, llega sola):** el firmware emite avisos asíncronos cada
~20 s con `msgid` **`0x6C02`** y **`0x6C12`** (2 bytes LE, °C, promedio de 4 lecturas).
Son **dos sensores** (dos canales del ADC del MCU) con calibraciones distintas que
vigilan la **patilla izquierda**; con el primero en **53 °C** o el segundo en **43 °C**
los lentes **apagan la pantalla por calor** (aviso de firmware *«Left leg excess
temperature»*). La app escucha estos avisos entre comandos para mostrar la temperatura.

### Cómo se reconstruyó

El tráfico USB entre los lentes y el host se **capturó con `usbmon` + Wireshark en
Linux**. Con la captura corriendo se fueron **accionando los botones físicos de los
Air 2 Pro** —el del **dimmer** por sus 3 niveles (0% → 35% → 100%) y los de **brillo**
subiendo y bajando—, mirando qué mensaje USB aparecía en cada paso. Así se identificaron
el **framing** del paquete (`0xFD` + CRC32, `len`, `msgid`), las **lecturas** de nivel y
de brillo, y que la **temperatura llega sola** en avisos del firmware (sin pedirla). El
juego completo de comandos (incluido *fijar* nivel y brillo) se contrastó con las fuentes
que el código referencia:

- el **framing del paquete** (header `0xFD`, CRC32, `len`, `msgid`) coincide con el
  formato del `xrealInterfaceLibrary`;
- los **IDs de comando** y el comportamiento de temperatura corresponden al **firmware
  MCU 09.1.00.180** del Air 2 / Air 2 Pro.

Para validar los intercambios en vivo, la app trae un **diagnóstico en hexadecimal**
(`lastTx` / `lastRx` en `XrealMcu`) que muestra cada comando enviado y su respuesta.

## Compilar

Proyecto Gradle estándar (módulos `app` y `wear`):

```
./gradlew :app:assembleRelease :wear:assembleRelease
```

La keystore de firma **no** está en el repo.

## Licencia

[MIT](LICENSE) © 2026 guillermopsico. No afiliado a XREAL; «XREAL» y «Air 2 Pro» son
marcas de sus respectivos dueños.
