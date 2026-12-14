package ca.saboor.larpdot.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.Display;
import android.view.SurfaceControlViewHost;
import android.widget.TextView;
import java.util.HashMap;

public final class TestIslandProvider extends Service {
    private final HashMap<IBinder, SurfaceControlViewHost> views = new HashMap<>();
    private Messenger subscriber;
    private int subscriberUid = -1;

    private void publish(String title) throws RemoteException {
        Bundle content = new Bundle();
        content.putString("title", title);
        content.putString("compact", "1/4");
        content.putString("track", "Instrumented song");
        content.putString("attachment", "Current lyric");
        content.putBoolean("expandedSurface", Build.VERSION.SDK_INT >= 30);
        Message snapshot = Message.obtain(null, 3);
        snapshot.setData(content);
        subscriber.send(snapshot);
    }

    @Override public IBinder onBind(Intent intent) {
        return new Messenger(new Handler(Looper.getMainLooper(), message -> {
            try {
                if (message.replyTo == null) return true;
                if (message.what == 1 && message.arg1 == 1) {
                    String[] callers = getPackageManager().getPackagesForUid(message.sendingUid);
                    if (callers == null || !java.util.Arrays.asList(callers).contains("ca.saboor.larpdot")) return true;
                    subscriber = message.replyTo;
                    subscriberUid = message.sendingUid;
                    publish("Instrumented provider");
                } else if (message.sendingUid == subscriberUid && Build.VERSION.SDK_INT >= 30) {
                    IBinder id = message.replyTo.getBinder();
                    if (message.what == 4) {
                        Bundle request = message.getData();
                        Display display = getSystemService(DisplayManager.class).getDisplay(request.getInt("displayId"));
                        Context displayContext = createDisplayContext(display);
                        SurfaceControlViewHost host = new SurfaceControlViewHost(displayContext, display, request.getBinder("hostToken"));
                        TextView label = new TextView(displayContext);
                        label.setText("Provider surface");
                        host.setView(label, request.getInt("widthPx"), request.getInt("heightPx"));
                        views.put(id, host);
                        SurfaceControlViewHost.SurfacePackage surface = host.getSurfacePackage();
                        Message reply = Message.obtain(null, 5);
                        reply.getData().putParcelable("surface", surface);
                        reply.getData().putParcelable("snapshot", Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888));
                        try { message.replyTo.send(reply); } finally { surface.release(); }
                    } else if (message.what == 7 && views.containsKey(id)) {
                        publish("Provider tap received");
                    } else if (message.what == 6) {
                        SurfaceControlViewHost old = views.remove(id);
                        if (old != null) old.release();
                    }
                }
            } catch (RemoteException ignored) { }
            return true;
        })).getBinder();
    }

    @Override public boolean onUnbind(Intent intent) {
        if (Build.VERSION.SDK_INT >= 30) {
            for (SurfaceControlViewHost host : views.values()) host.release();
            views.clear();
        }
        subscriber = null;
        subscriberUid = -1;
        return false;
    }
}
