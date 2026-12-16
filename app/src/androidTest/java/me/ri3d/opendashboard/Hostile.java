package me.ri3d.opendashboard;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;

/**
 * Car data apps that do everything wrong. They speak the interface by hand, without the library that would keep them
 * from it, and in Java, because their processes have neither the launcher's classes nor Kotlin's.
 */
public abstract class Hostile extends Service {
    private static final String SAYS = "me.ri3d.opendashboard.provider.IProviderCallback";
    private static final int CONNECT = IBinder.FIRST_CALL_TRANSACTION + 1;
    private static final int ON_CONNECTED = IBinder.FIRST_CALL_TRANSACTION + 1;
    private static final int ON_VALUES = IBinder.FIRST_CALL_TRANSACTION + 3;
    private static final int ON_STATE = IBinder.FIRST_CALL_TRANSACTION + 4;

    abstract void behave(IBinder launcher) throws RemoteException;

    /** For what comes after the connection. */
    void called() {
    }

    @Override
    public IBinder onBind(Intent intent) {
        return new Binder() {
            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                if (code != CONNECT) {
                    called();
                    return true;
                }
                data.enforceInterface("me.ri3d.opendashboard.provider.IProvider");
                data.readInt();
                final IBinder launcher = data.readStrongBinder();
                new Thread() {
                    @Override
                    public void run() {
                        try {
                            behave(launcher);
                        } catch (RemoteException e) {
                            // The launcher is gone, or has had enough.
                        }
                    }
                }.start();
                return true;
            }
        };
    }

    /** Nothing of it may be left for the next one, or for the next run: neither its messages nor a thread that hangs. */
    @Override
    public void onDestroy() {
        Process.killProcess(Process.myPid());
    }

    private static Parcel begin() {
        Parcel p = Parcel.obtain();
        p.writeInterfaceToken(SAYS);
        return p;
    }

    /** How often a message is sent again that Android refused because too many others were still waiting. */
    static int patience = 0;

    private static void send(IBinder launcher, int code, Parcel p) throws RemoteException {
        try {
            for (int i = 0; ; i++) {
                try {
                    launcher.transact(code, p, null, IBinder.FLAG_ONEWAY);
                    return;
                } catch (RemoteException e) {
                    if (i >= patience) throw e;
                    SystemClock.sleep(100);
                }
            }
        } finally {
            p.recycle();
        }
    }

    static void connected(IBinder launcher) throws RemoteException {
        Parcel p = begin();
        p.writeInt(1);
        send(launcher, ON_CONNECTED, p);
    }

    static void values(IBinder launcher, String[] keys, int[] kinds, double[] numbers, String[] texts, long[] measured) throws RemoteException {
        Parcel p = begin();
        p.writeStringArray(keys);
        p.writeIntArray(kinds);
        p.writeDoubleArray(numbers);
        p.writeStringArray(texts);
        p.writeLongArray(measured);
        send(launcher, ON_VALUES, p);
    }

    static void speed(IBinder launcher, double v) throws RemoteException {
        values(launcher, new String[]{"vehicle.speed"}, new int[]{1}, new double[]{v}, new String[]{null}, new long[]{SystemClock.elapsedRealtime()});
    }

    /** Never stops talking. */
    public static class Flooding extends Hostile {
        @Override
        void behave(IBinder launcher) throws RemoteException {
            connected(launcher);
            for (double v = 0; ; v++) speed(launcher, v % 100);
        }
    }

    /** Sends what nobody should, and one proper value at the end. */
    public static class Garbage extends Hostile {
        @Override
        void behave(IBinder launcher) throws RemoteException {
            patience = 50;
            connected(launcher);
            values(launcher, null, null, null, null, null);
            values(launcher, new String[]{"vehicle.speed", null, "system.time"}, new int[]{1}, new double[]{1}, new String[0], new long[0]);
            values(launcher, new String[]{null, "system.time", "vehicle.speed"}, new int[]{1, 1, 99}, new double[]{1, 2, 3}, new String[3], new long[]{Long.MAX_VALUE, 0, Long.MIN_VALUE});
            char[] much = new char[100000];
            java.util.Arrays.fill(much, '\u202E');
            values(launcher, new String[]{"vehicle.gear"}, new int[]{3}, new double[]{0}, new String[]{new String(much)}, new long[]{0});
            values(launcher, new String[]{"vehicle.warnings"}, new int[]{4}, new double[]{0}, new String[]{new String(new char[20000]).replace('\0', '[')}, new long[]{0});
            // Arrays that claim to be larger than any memory.
            for (int length : new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE - 8, 100000000, -7}) {
                Parcel p = begin();
                p.writeInt(length);
                send(launcher, ON_VALUES, p);
            }
            Parcel state = begin();
            state.writeInt(-5);
            state.writeString(new String(much));
            send(launcher, ON_STATE, state);
            Parcel wrong = Parcel.obtain();
            wrong.writeInterfaceToken("somebody.else");
            send(launcher, ON_VALUES, wrong);
            send(launcher, ON_VALUES, Parcel.obtain());
            send(launcher, IBinder.LAST_CALL_TRANSACTION, begin());
            SystemClock.sleep(500);
            speed(launcher, 42);
        }
    }

    /** Accepts the connection and then never comes back from any call. */
    public static class Hanging extends Hostile {
        @Override
        void behave(IBinder launcher) throws RemoteException {
            connected(launcher);
            // The calls waiting here also keep out Android's order to stop. Old versions would leave it hanging for the next run.
            SystemClock.sleep(8000);
            Process.killProcess(Process.myPid());
        }

        @Override
        void called() {
            while (true) SystemClock.sleep(60000);
        }
    }

    /** Dies as soon as it is spoken to. */
    public static class Crashing extends Hostile {
        @Override
        void behave(IBinder launcher) {
            Process.killProcess(Process.myPid());
        }
    }
}
