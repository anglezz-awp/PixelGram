package org.telegram.messenger.camera;

import android.os.Build;
import androidx.annotation.Nullable;

import java.util.concurrent.CountDownLatch;

public class CameraSessionWrapper {
    public CameraSession camera1Session;
    public Camera2Session camera2Session;

    public boolean isInitiated() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.isInitied();
        }
        return camera1Session != null && camera1Session.isInitied();
    }

    public int getWorldAngle() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getWorldAngle();
        }
        return camera1Session != null ? camera1Session.getWorldAngle() : 0;
    }

    public int getCurrentOrientation() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getCurrentOrientation();
        }
        return camera1Session != null ? camera1Session.getCurrentOrientation() : 0;
    }

    public int getDisplayOrientation() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getDisplayOrientation();
        }
        return camera1Session != null ? camera1Session.getDisplayOrientation() : 0;
    }

    @Deprecated
    public int getCameraId() {
        if (camera2Session != null && camera2Session.cameraInfo != null) {
            return camera2Session.cameraInfo.cameraId;
        }
        return camera1Session != null ? camera1Session.cameraInfo.cameraId : 0;
    }

    public void stopVideoRecording() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.stopVideoRecording();
            return;
        }
        if (camera1Session != null) {
            camera1Session.stopVideoRecording();
        }
    }

    public void setOptimizeForBarcode(boolean optimize) {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.setOptimizeForBarcode(optimize);
            return;
        }
        if (camera1Session != null) {
            camera1Session.setOptimizeForBarcode(optimize);
        }
    }

    public void setCurrentFlashMode(String flashMode) {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.setCurrentFlashMode(flashMode);
            return;
        }
        if (camera1Session != null) {
            camera1Session.setCurrentFlashMode(flashMode);
        }
    }

    public String getCurrentFlashMode() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getCurrentFlashMode();
        }
        return camera1Session != null ? camera1Session.getCurrentFlashMode() : null;
    }

    public String getNextFlashMode() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getNextFlashMode();
        }
        return camera1Session != null ? camera1Session.getNextFlashMode() : null;
    }

    public boolean hasFlashModes() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return !camera2Session.availableFlashModes.isEmpty();
        }
        return camera1Session != null && !camera1Session.availableFlashModes.isEmpty();
    }

    public void setFlipFront(boolean flip) {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.setFlipFront(flip);
            return;
        }
        if (camera1Session != null) {
            camera1Session.setFlipFront(flip);
        }
    }

    public boolean isSameTakePictureOrientation() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.isSameTakePictureOrientation();
        }
        return camera1Session == null || camera1Session.isSameTakePictureOrientation();
    }

    public void updateRotation() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.updateRotation();
            return;
        }
        if (camera1Session != null) {
            camera1Session.updateRotation();
        }
    }

    public void setZoom(float zoom) {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.setZoom(zoom);
            return;
        }
        if (camera1Session != null) {
            camera1Session.setZoom(zoom);
        }
    }

    public void setZoomRatio(float ratio) {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.setZoomRatio(ratio);
            return;
        }
        if (camera1Session != null) {
            float max = getMaxZoomRatio();
            camera1Session.setZoom(max <= 1f ? 0f : Math.max(0f, Math.min(1f, (ratio - 1f) / (max - 1f))));
        }
    }

    public float getMinZoomRatio() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getMinZoomRatio();
        }
        return 1f;
    }

    public float getMaxZoomRatio() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getMaxZoomRatio();
        }
        if (camera1Session != null && camera1Session.getMaxZoom() > 0) {
            return 4f;
        }
        return 1f;
    }

    public float getZoomRatio() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getZoomRatio();
        }
        return 1f;
    }

    public float getGlDigitalZoom() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getGlDigitalZoom();
        }
        return 1f;
    }

    public float[] getZoomPresets() {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return camera2Session.getZoomPresets();
        }
        return null;
    }

    public void focusToRect(android.graphics.Rect focusRect, android.graphics.Rect meteringRect) {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.focusToRect(focusRect, meteringRect);
            return;
        }
        if (camera1Session != null) {
            camera1Session.focusToRect(focusRect, meteringRect);
        }
    }

    public void destroy(boolean async, Runnable before, Runnable after) {
        if (camera2Session != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            camera2Session.destroy(async, before, after);
            return;
        }
        if (camera1Session != null) {
            CameraController.getInstance().close(camera1Session, !async ? new CountDownLatch(1) : null, before, after);
        }
    }

    public Object getObject() {
        if (camera2Session != null) {
            return camera2Session;
        }
        return camera1Session;
    }

    public static CameraSessionWrapper of(CameraSession session) {
        CameraSessionWrapper wrapper = new CameraSessionWrapper();
        wrapper.camera1Session = session;
        return wrapper;
    }

    public static CameraSessionWrapper of(Camera2Session session) {
        CameraSessionWrapper wrapper = new CameraSessionWrapper();
        wrapper.camera2Session = session;
        return wrapper;
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (obj instanceof CameraSession) {
            return obj == camera1Session;
        } else if (obj instanceof Camera2Session) {
            return obj == camera2Session;
        } else if (obj instanceof CameraSessionWrapper) {
            CameraSessionWrapper wrapper = (CameraSessionWrapper) obj;
            return wrapper == this || (wrapper.camera1Session == camera1Session && wrapper.camera2Session == camera2Session);
        }
        return false;
    }
}
