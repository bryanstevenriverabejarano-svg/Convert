package salve.devices;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

/** Legacy transaction surface retained only to reject obsolete privileged requests. */
public class ShizukuSettingsService extends Binder {
    static final String DESCRIPTOR = "salve.devices.ShizukuSettingsService";
    static final int APPLY = IBinder.FIRST_CALL_TRANSACTION;
    static final int FREE_MEMORY = IBinder.FIRST_CALL_TRANSACTION + 1;
    static final int DESTROY = 16777115;

    public ShizukuSettingsService() { }

    @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        // Old bridge clients receive an explicit non-success response. No privileged
        // process launch, setting mutation, verification read or background closing.
        if (code == APPLY || code == FREE_MEMORY) {
            data.enforceInterface(DESCRIPTOR);
            if (reply != null) {
                reply.writeNoException();
                reply.writeInt(-1);
                if (code == APPLY) reply.writeString("");
            }
            return true;
        }
        // No System.exit or other process operation is needed for this inert service.
        if (code == DESTROY) {
            if (reply != null) reply.writeNoException();
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }
}
