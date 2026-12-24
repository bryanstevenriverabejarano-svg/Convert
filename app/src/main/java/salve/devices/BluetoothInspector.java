package salve.devices;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Real, read-only GATT inspection of a device the user has already paired and selected. */
public final class BluetoothInspector {
    public interface Listener {
        void onStatus(String status);
        void onServices(List<String> serviceIds);
        default void onResult(List<String> serviceIds, String summary) {
            onServices(serviceIds);
            onStatus(summary);
        }
    }

    private static final UUID BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private static final UUID ENVIRONMENT = UUID.fromString("0000181a-0000-1000-8000-00805f9b34fb");
    private static final UUID TEMPERATURE = UUID.fromString("00002a6e-0000-1000-8000-00805f9b34fb");
    private static final UUID HUMIDITY = UUID.fromString("00002a6f-0000-1000-8000-00805f9b34fb");
    private final java.util.ArrayDeque<BluetoothGattCharacteristic> queue = new java.util.ArrayDeque<>();
    private final List<String> readings = new ArrayList<>();
    private final List<String> observedServices = new ArrayList<>();
    private UUID waiting;
    private final Context context;
    private final Listener listener;
    private final java.util.function.BooleanSupplier sessionCurrent;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothGatt current;
    private int generation;
    private Runnable timeout;

    public BluetoothInspector(Context context, Listener listener, java.util.function.BooleanSupplier sessionCurrent) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.sessionCurrent=sessionCurrent;
    }

    public void connect(BluetoothDevice device) {
        disconnect();
        if (!allowedSession() || !hasPermission()) { listener.onStatus("Falta permiso para conectar por Bluetooth."); return; }
        final int attempt = generation;
        try {
            if (device == null || device.getBondState() != BluetoothDevice.BOND_BONDED) {
                listener.onStatus("Selecciona un dispositivo ya emparejado en los ajustes de Android.");
                return;
            }
            if (device.getType() == BluetoothDevice.DEVICE_TYPE_CLASSIC) {
                listener.onStatus("Este dispositivo usa Bluetooth clásico. Este inspector solo admite servicios BLE/GATT.");
                return;
            }
            listener.onStatus("Solicitando conexión BLE; esperando respuesta del dispositivo…");
            current = device.connectGatt(context, false, new BluetoothGattCallback() {
                @Override public void onConnectionStateChange(BluetoothGatt gatt, int status, int state) {
                    main.post(() -> {
                        if (!authorizedCurrent(attempt, gatt)) return;
                        if (status != BluetoothGatt.GATT_SUCCESS) { fail("La conexión Bluetooth falló (" + status + ")."); return; }
                        if (state == BluetoothProfile.STATE_CONNECTED) {
                            try {
                                listener.onStatus("Conexión GATT establecida. Consultando servicios…");
                                if (!authorizedCurrent(attempt, gatt)) return;
                                if (!gatt.discoverServices()) { fail("El dispositivo no aceptó la consulta de servicios."); return; }
                                deadline("El dispositivo no respondió a la consulta de servicios.", 15_000);
                            } catch (SecurityException error) { fail("El permiso Bluetooth fue revocado."); }
                        } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                            fail("El dispositivo se desconectó.");
                        }
                    });
                }

                @Override public void onServicesDiscovered(BluetoothGatt gatt, int status) {
                    main.post(() -> {
                        if (!authorizedCurrent(attempt, gatt) || waiting != null) return;
                        cancelDeadline();
                        if (status != BluetoothGatt.GATT_SUCCESS) { fail("No se pudieron consultar los servicios (" + status + ")."); return; }
                        try {
                            observedServices.clear();
                            for (BluetoothGattService service : gatt.getServices())
                                observedServices.add(service.getUuid().toString());
                            if (!authorizedCurrent(attempt, gatt)) return;
                            enqueue(gatt.getService(BATTERY_SERVICE), BATTERY_LEVEL);
                            enqueue(gatt.getService(ENVIRONMENT), TEMPERATURE);
                            enqueue(gatt.getService(ENVIRONMENT), HUMIDITY);
                            readNext(gatt);
                        } catch (RuntimeException revoked) { fail("No se pudo completar la consulta Bluetooth."); }
                    });
                }

                @Override public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
                    byte[] value = characteristic.getValue();
                    readResult(attempt, gatt, characteristic.getUuid(), value == null ? null : value.clone(), status);
                }

                @Override public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, byte[] value, int status) {
                    readResult(attempt, gatt, characteristic.getUuid(), value == null ? null : value.clone(), status);
                }
            }, BluetoothDevice.TRANSPORT_LE);
            if (current == null) { fail("Android no pudo iniciar la conexión GATT."); return; }
            deadline("El dispositivo no respondió a la conexión BLE.", 15_000);
        } catch (SecurityException error) {
            fail("No se pudo conectar: falta permiso Bluetooth.");
        } catch (RuntimeException error) {
            fail("Android no pudo iniciar esta conexión Bluetooth.");
        }
    }

    private void enqueue(BluetoothGattService service, UUID id) {
        BluetoothGattCharacteristic c = service == null ? null : service.getCharacteristic(id);
        if (c != null && (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0) queue.add(c);
    }

    private void readNext(BluetoothGatt gatt) {
        final int attempt = generation;
        try {
            if (!authorizedCurrent(attempt, gatt)) return;
            while (!queue.isEmpty()) {
                if (!authorizedCurrent(attempt, gatt)) return;
                BluetoothGattCharacteristic c = queue.removeFirst();
                waiting = c.getUuid();
                if (gatt.readCharacteristic(c)) {
                    listener.onStatus("Consultando lecturas BLE…");
                    if (!authorizedCurrent(attempt, gatt)) return;
                    deadline("Se agotó el tiempo de lectura BLE.", 8000);
                    return;
                }
                waiting = null;
                readings.add("Lectura rechazada");
            }
            String summary = readings.isEmpty() ? "Sin batería ni sensores ambientales estándar legibles."
                    : String.join(" · ", readings);
            List<String> services = new ArrayList<>(observedServices);
            BluetoothDevice device = gatt.getDevice();
            boolean delivered = BluetoothResultDelivery.complete(
                    () -> isCurrent(attempt, gatt) && authorizedDevice(device), this::disconnect,
                    () -> generation == attempt + 1 && current == null && authorizedDevice(device),
                    () -> listener.onResult(services, summary));
            if (!delivered && generation == attempt + 1 && current == null)
                listener.onStatus("El permiso o emparejamiento Bluetooth ya no está vigente. He descartado las lecturas.");
        } catch (RuntimeException revoked) { fail("No se pudo completar la consulta Bluetooth."); }
    }

    static String decode(UUID id, byte[] value) {
        if (value == null) return null;
        if (BATTERY_LEVEL.equals(id))
            return value.length == 1 && (value[0] & 255) <= 100 ? "Batería: " + (value[0] & 255) + " %" : null;
        if (value.length != 2) return null;
        int raw = (value[0] & 255) | ((value[1] & 255) << 8);
        if (TEMPERATURE.equals(id) && (short) raw >= -27315)
            return String.format(java.util.Locale.ROOT, "Temperatura: %.2f °C", (short) raw / 100.0);
        if (HUMIDITY.equals(id) && raw <= 10000)
            return String.format(java.util.Locale.ROOT, "Humedad: %.2f %%", raw / 100.0);
        return null;
    }

    private void readResult(int attempt, BluetoothGatt gatt, UUID characteristic, byte[] value, int status) {
        main.post(() -> {
            if (!authorizedCurrent(attempt, gatt) || !characteristic.equals(waiting)) return;
            cancelDeadline();
            waiting = null;
            String result = status == BluetoothGatt.GATT_SUCCESS ? decode(characteristic, value) : null;
            readings.add(result == null ? "Lectura no disponible" : result);
            readNext(gatt);
        });
    }

    private boolean hasPermission() {
        String permission = Build.VERSION.SDK_INT >= 31 ? Manifest.permission.BLUETOOTH_CONNECT : Manifest.permission.BLUETOOTH;
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isCurrent(int attempt, BluetoothGatt gatt) { return generation == attempt && current == gatt; }

    private boolean allowedSession(){try{return sessionCurrent!=null&&sessionCurrent.getAsBoolean();}catch(RuntimeException revoked){return false;}}
    private boolean authorizedDevice(BluetoothDevice device) {
        try {
            return allowedSession() && device != null && hasPermission() && device.getBondState() == BluetoothDevice.BOND_BONDED;
        } catch (RuntimeException revoked) { return false; }
    }

    private boolean authorizedCurrent(int attempt, BluetoothGatt gatt) {
        if (!isCurrent(attempt, gatt)) return false;
        boolean allowed;
        try { allowed = authorizedDevice(gatt.getDevice()); }
        catch (RuntimeException revoked) { allowed = false; }
        if (!allowed) fail("El permiso o emparejamiento Bluetooth ya no está vigente. He descartado las lecturas.");
        return allowed;
    }


    private void deadline(String message, long milliseconds) {
        cancelDeadline();
        final int attempt = generation;
        final BluetoothGatt expected = current;
        timeout = () -> { if (isCurrent(attempt, expected)) fail(message); };
        main.postDelayed(timeout, milliseconds);
    }

    private void cancelDeadline() {
        if (timeout != null) main.removeCallbacks(timeout);
        timeout = null;
    }

    private void fail(String message) { disconnect(); listener.onStatus(message); }

    public void disconnect() {
        generation++;
        waiting = null; queue.clear(); readings.clear(); observedServices.clear();
        cancelDeadline();
        BluetoothGatt previous = current;
        current = null;
        if (previous != null) {
            try { previous.disconnect(); } catch (RuntimeException ignored) { }
            try { previous.close(); } catch (RuntimeException ignored) { }
        }
    }
}
