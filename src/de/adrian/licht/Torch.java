package de.adrian.licht;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;

/** Kleine Hilfsklasse rund um die Taschenlampe (Kamera-Blitz). */
final class Torch {
    private static String cameraId;
    private static volatile boolean on = false;
    private static boolean callbackRegistered = false;

    private Torch() {}

    static synchronized void init(Context ctx) {
        if (callbackRegistered) return;
        CameraManager cm = (CameraManager) ctx.getApplicationContext().getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) return;
        cameraId = findFlashCamera(cm);
        cm.registerTorchCallback(new CameraManager.TorchCallback() {
            @Override
            public void onTorchModeChanged(String id, boolean enabled) {
                if (id.equals(cameraId)) on = enabled;
            }
        }, new Handler(Looper.getMainLooper()));
        callbackRegistered = true;
    }

    private static String findFlashCamera(CameraManager cm) {
        try {
            String fallback = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics c = cm.getCameraCharacteristics(id);
                Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash == null || !flash) continue;
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) return id;
                if (fallback == null) fallback = id;
            }
            return fallback;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean hasFlash(Context ctx) {
        init(ctx);
        return cameraId != null;
    }

    static boolean isOn() {
        return on;
    }

    static boolean set(Context ctx, boolean enable) {
        init(ctx);
        if (cameraId == null) return false;
        try {
            CameraManager cm = (CameraManager) ctx.getApplicationContext().getSystemService(Context.CAMERA_SERVICE);
            cm.setTorchMode(cameraId, enable);
            on = enable;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean toggle(Context ctx) {
        return set(ctx, !on);
    }
}
