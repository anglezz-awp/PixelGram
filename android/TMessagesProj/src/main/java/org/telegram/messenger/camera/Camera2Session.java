package org.telegram.messenger.camera;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.BitmapDrawable;
import android.hardware.Camera;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.text.TextUtils;
import android.util.Range;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

/**
 * PixelGram Camera2 backend for CameraView / StoryRecorder / ChatAttachAlertPhotoLayout.
 * Enables full optical/logical multi-camera zoom (0.6x ultrawide, 1x main, 2x..10x telephoto)
 * via CONTROL_ZOOM_RATIO while keeping full compatibility with CameraView's GL & VideoRecorder.
 */
@RequiresApi(api = Build.VERSION_CODES.R)
public class Camera2Session {

    private static final Set<String> UNOPENABLE_CAMERA2_IDS = Collections.synchronizedSet(new HashSet<>());
    private static volatile boolean camera2RejectedGlobally = false;

    public static boolean isCamera2Rejected() {
        return camera2RejectedGlobally;
    }

    public static void markCamera2Rejected() {
        camera2RejectedGlobally = true;
    }

    public final CameraInfo cameraInfo;
    public final ArrayList<String> availableFlashModes = new ArrayList<>();

    private final Size previewSize;
    private final Size pictureSize;
    private final boolean isFrontface;

    private CameraManager cameraManager;
    private HandlerThread bgThread;
    private Handler bgHandler;

    private String camera2Id;
    private String wideCamera2Id;
    private CameraCharacteristics wideCharacteristics;
    private org.pixelgram.camera.DeviceCameraTweaks.TelephotoInfo teleInfo;
    private boolean usingTele;
    private boolean switchingLens;
    private boolean pendingReopenAfterClose;
    private volatile float extraGlZoom = 1f;
    private CameraCharacteristics characteristics;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private CaptureRequest.Builder previewBuilder;
    private Surface previewSurface;
    private ImageReader imageReader;
    private SurfaceTexture targetTexture;

    private volatile boolean initied;
    private volatile boolean destroyed;
    private final Runnable reopenTimeoutRunnable = () -> {
        if (pendingReopenAfterClose && !destroyed) {
            pendingReopenAfterClose = false;
            android.util.Log.w("PixelGramCam", "Camera2Session reopen timeout fallback -> opening " + camera2Id);
            openSelectedCameraAfterClose();
        }
    };
    private boolean flipFront = true;
    private boolean isVideo;
    private boolean flashSupported;
    private String currentFlashMode = Camera.Parameters.FLASH_MODE_OFF;

    private float minZoomRatio = 1f;
    private float maxZoomRatio = 1f;
    private float currentZoomRatio = 1f;

    private int displayOrientation;
    private int sensorOrientation = 90;
    private int worldAngle = 0;

    private OrientationEventListener orientationEventListener;
    private int lastOrientation = -1;
    private int jpegOrientation = OrientationEventListener.ORIENTATION_UNKNOWN;
    private boolean sameTakePictureOrientation = true;

    private File pendingPhotoFile;
    private boolean pendingPhotoIgnoreOrientation;
    private Utilities.Callback<Integer> pendingPhotoCallback;

    private Runnable onOpenedCallback;
    private Runnable onFallbackCallback;
    private boolean openedNotified;

    public Camera2Session(CameraInfo info, Size preview, Size picture) {
        this.cameraInfo = info;
        this.previewSize = preview;
        this.pictureSize = picture;
        this.isFrontface = info != null && info.frontCamera != 0;

        SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("camera", Activity.MODE_PRIVATE);
        currentFlashMode = prefs.getString(isFrontface ? "flashMode_front" : "flashMode", Camera.Parameters.FLASH_MODE_OFF);

        try {
            cameraManager = (CameraManager) ApplicationLoader.applicationContext.getSystemService(Context.CAMERA_SERVICE);
            selectCamera2Device();
        } catch (Throwable e) {
            FileLog.e(e);
        }

        try {
            orientationEventListener = new OrientationEventListener(ApplicationLoader.applicationContext) {
                @Override
                public void onOrientationChanged(int orientation) {
                    if (orientationEventListener == null || !initied || orientation == ORIENTATION_UNKNOWN) {
                        return;
                    }
                    jpegOrientation = roundOrientation(orientation, jpegOrientation);
                    int rot = ((WindowManager) ApplicationLoader.applicationContext.getSystemService(Context.WINDOW_SERVICE))
                            .getDefaultDisplay().getRotation();
                    if (lastOrientation != rot) {
                        lastOrientation = rot;
                        updateRotation();
                    }
                }
            };
            if (orientationEventListener.canDetectOrientation()) {
                orientationEventListener.enable();
            } else {
                orientationEventListener.disable();
                orientationEventListener = null;
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        updateRotation();
    }

    private void selectCamera2Device() throws CameraAccessException {
        if (cameraManager == null) return;
        int wantedFacing = isFrontface ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;

        ArrayList<String> candidateIds = new ArrayList<>();
        Set<String> publicIds = new HashSet<>();
        for (String id : cameraManager.getCameraIdList()) {
            publicIds.add(id);
            if (!UNOPENABLE_CAMERA2_IDS.contains(id)) {
                candidateIds.add(id);
            }
        }
        if (!isFrontface) {
            for (int extra = 0; extra <= 7; extra++) {
                String id = String.valueOf(extra);
                if (!publicIds.contains(id) && !UNOPENABLE_CAMERA2_IDS.contains(id)) {
                    candidateIds.add(id);
                }
            }
        }
        if (candidateIds.isEmpty()) {
            Collections.addAll(candidateIds, cameraManager.getCameraIdList());
        }

        String bestId = null;
        CameraCharacteristics bestChars = null;
        int bestScore = Integer.MIN_VALUE;

        for (String id : candidateIds) {
            CameraCharacteristics cc;
            try {
                cc = cameraManager.getCameraCharacteristics(id);
            } catch (IllegalArgumentException | SecurityException | CameraAccessException ignore) {
                continue;
            }
            Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
            if (facing == null || facing != wantedFacing) continue;
            StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null || map.getOutputSizes(SurfaceTexture.class) == null) continue;

            boolean isPublic = publicIds.contains(id);
            int score = 0;
            if (isPublic) score += 20000;
            boolean hasFlash = Boolean.TRUE.equals(cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
            if (hasFlash) score += 10000;
            try {
                Set<String> phys = cc.getPhysicalCameraIds();
                if (phys != null) score += phys.size() * 500;
            } catch (Throwable ignore) {
            }
            Range<Float> range = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null) {
                if (range.getLower() < 0.95f) score += 200;
                score += Math.round(Math.min(12f, range.getUpper()) * 10f);
            }
            if (score > bestScore) {
                bestScore = score;
                bestId = id;
                bestChars = cc;
            }
        }

        if (bestId != null && bestChars != null) {
            wideCamera2Id = bestId;
            wideCharacteristics = bestChars;
            camera2Id = bestId;
            characteristics = bestChars;
            usingTele = false;
            teleInfo = isFrontface
                    ? null
                    : org.pixelgram.camera.DeviceCameraTweaks.discoverTelephoto(
                            cameraManager, bestId, bestChars, UNOPENABLE_CAMERA2_IDS);
            android.util.Log.i("PixelGramCam", "Camera2Session selected=" + bestId
                    + " (front=" + isFrontface + "), tele="
                    + (teleInfo != null ? (teleInfo.cameraId + " @" + teleInfo.opticalZoom + "x thresh=" + teleInfo.switchThreshold) : "none"));
            updateCapabilitiesForWide(bestChars);
            currentZoomRatio = 1f;
            extraGlZoom = 1f;
        }
    }

    private void updateCapabilitiesForWide(CameraCharacteristics cc) {
        Integer sensor = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
        if (sensor != null) sensorOrientation = sensor;
        flashSupported = Boolean.TRUE.equals(cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
        availableFlashModes.clear();
        if (flashSupported) {
            availableFlashModes.add(Camera.Parameters.FLASH_MODE_OFF);
            availableFlashModes.add(Camera.Parameters.FLASH_MODE_ON);
            availableFlashModes.add(Camera.Parameters.FLASH_MODE_AUTO);
        }
        if (availableFlashModes.isEmpty()) {
            currentFlashMode = Camera.Parameters.FLASH_MODE_OFF;
        } else if (!availableFlashModes.contains(currentFlashMode)) {
            currentFlashMode = availableFlashModes.get(0);
        }
        float hwMax = 1f;
        Range<Float> zRange = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
        if (zRange != null) {
            minZoomRatio = Math.max(0.4f, Math.min(1f, zRange.getLower()));
            hwMax = Math.max(1f, zRange.getUpper());
        } else {
            Float dig = cc.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            minZoomRatio = 1f;
            hwMax = dig != null ? Math.max(1f, dig) : 1f;
        }
        maxZoomRatio = isFrontface
                ? Math.min(10f, hwMax)
                : org.pixelgram.camera.DeviceCameraTweaks.getDeviceMaxZoom(teleInfo != null, hwMax);
    }

    public float getGlDigitalZoom() {
        return extraGlZoom;
    }

    public float[] getZoomPresets() {
        return org.pixelgram.camera.DeviceCameraTweaks.buildPresets(minZoomRatio, maxZoomRatio, isFrontface ? null : teleInfo);
    }

    @SuppressLint("MissingPermission")
    public void open(final SurfaceTexture texture, final Runnable callback, final Runnable prestartCallback, final Runnable fallbackToCamera1) {
        if (texture == null || cameraManager == null || camera2Id == null) {
            if (fallbackToCamera1 != null) AndroidUtilities.runOnUIThread(fallbackToCamera1);
            return;
        }
        this.targetTexture = texture;
        this.onOpenedCallback = callback;
        this.onFallbackCallback = fallbackToCamera1;
        this.openedNotified = false;

        ensureBgThread();
        bgHandler.post(() -> {
            if (destroyed) return;
            try {
                if (prestartCallback != null) {
                    prestartCallback.run();
                }
                android.util.Size[] jpegSizes = null;
                StreamConfigurationMap map = characteristics != null ? characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) : null;
                if (map != null) {
                    jpegSizes = map.getOutputSizes(ImageFormat.JPEG);
                }
                int picW = pictureSize != null ? pictureSize.getWidth() : 1920;
                int picH = pictureSize != null ? pictureSize.getHeight() : 1080;
                if (jpegSizes != null && jpegSizes.length > 0) {
                    android.util.Size chosen = pickBestJpegSize(jpegSizes, picW, picH);
                    picW = chosen.getWidth();
                    picH = chosen.getHeight();
                }
                imageReader = ImageReader.newInstance(picW, picH, ImageFormat.JPEG, 2);
                imageReader.setOnImageAvailableListener(this::handleCapturedImage, bgHandler);

                if (previewSize != null) {
                    texture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
                }
                previewSurface = new Surface(texture);

                cameraManager.openCamera(camera2Id, new CameraDevice.StateCallback() {
                    @Override
                    public void onOpened(@NonNull CameraDevice device) {
                        if (destroyed) {
                            device.close();
                            return;
                        }
                        android.util.Log.i("PixelGramCam", "Camera2Session onOpened id=" + device.getId());
                        cameraDevice = device;
                        createCaptureSessionInternal();
                    }

                    @Override
                    public void onDisconnected(@NonNull CameraDevice device) {
                        if (cameraDevice == device) cameraDevice = null;
                        try { device.close(); } catch (Throwable ignore) {}
                    }

                    @Override
                    public void onError(@NonNull CameraDevice device, int error) {
                        android.util.Log.e("PixelGramCam", "Camera2Session onError id=" + device.getId() + " err=" + error);
                        if (cameraDevice == device) cameraDevice = null;
                        try { device.close(); } catch (Throwable ignore) {}
                        handleOpenFailure("CameraDevice.onError " + error);
                    }

                    @Override
                    public void onClosed(@NonNull CameraDevice device) {
                        if (pendingReopenAfterClose && !destroyed && bgHandler != null) {
                            pendingReopenAfterClose = false;
                            bgHandler.removeCallbacks(reopenTimeoutRunnable);
                            android.util.Log.i("PixelGramCam", "Camera2Session previous closed (" + device.getId() + "), opening " + camera2Id);
                            openSelectedCameraAfterClose();
                        }
                    }
                }, bgHandler);
            } catch (Throwable e) {
                FileLog.e(e);
                handleOpenFailure(e.getMessage());
            }
        });
    }

    private void handleOpenFailure(String reason) {
        if (destroyed) return;
        String failedId = camera2Id;
        android.util.Log.e("PixelGramCam", "Camera2Session handleOpenFailure id=" + failedId + " reason=" + reason);
        boolean transientBusy = reason != null && (reason.endsWith("onError 1") || reason.endsWith("onError 2"));
        if (failedId != null && !transientBusy) {
            UNOPENABLE_CAMERA2_IDS.add(failedId);
        }
        if (usingTele && wideCamera2Id != null && wideCharacteristics != null) {
            usingTele = false;
            switchingLens = false;
            if (!transientBusy) {
                teleInfo = null;
            }
            camera2Id = wideCamera2Id;
            characteristics = wideCharacteristics;
            reopenLensOnExistingSurface();
            return;
        }
        try {
            boolean wasPublic = false;
            for (String pub : cameraManager.getCameraIdList()) {
                if (pub.equals(failedId)) {
                    wasPublic = true;
                    break;
                }
            }
            if (!wasPublic) {
                selectCamera2Device();
                if (camera2Id != null && !camera2Id.equals(failedId)) {
                    open(targetTexture, onOpenedCallback, null, onFallbackCallback);
                    return;
                }
            }
        } catch (Throwable ignore) {
        }
        if (!openedNotified && onFallbackCallback != null) {
            Runnable fb = onFallbackCallback;
            onFallbackCallback = null;
            AndroidUtilities.runOnUIThread(fb);
        }
    }

    private void createCaptureSessionInternal() {
        if (destroyed || cameraDevice == null || previewSurface == null || imageReader == null) return;
        try {
            previewBuilder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            previewBuilder.addTarget(previewSurface);
            applyRepeatingDefaults(previewBuilder);

            cameraDevice.createCaptureSession(
                    Arrays.asList(previewSurface, imageReader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(@NonNull CameraCaptureSession session) {
                            if (destroyed || cameraDevice == null) {
                                try { session.close(); } catch (Throwable ignore) {}
                                return;
                            }
                            captureSession = session;
                            updateRepeatingRequest();
                            if (!openedNotified) {
                                openedNotified = true;
                                if (onOpenedCallback != null) {
                                    AndroidUtilities.runOnUIThread(onOpenedCallback);
                                }
                            }
                        }

                        @Override
                        public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                            handleOpenFailure("onConfigureFailed");
                        }
                    },
                    bgHandler
            );
        } catch (Throwable e) {
            FileLog.e(e);
            handleOpenFailure(e.getMessage());
        }
    }

    private void applyRepeatingDefaults(CaptureRequest.Builder builder) {
        if (builder == null) return;
        builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        int[] afModes = characteristics != null ? characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) : null;
        if (containsInt(afModes, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        } else if (containsInt(afModes, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        }
        float relZoom = computeRelativeSensorZoom(currentZoomRatio);
        if (characteristics != null) {
            Range<Float> zRange = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (zRange != null) {
                float r = Math.max(zRange.getLower(), Math.min(zRange.getUpper(), relZoom));
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, r);
                extraGlZoom = relZoom > zRange.getUpper() ? Math.min(20f, relZoom / zRange.getUpper()) : 1f;
            } else {
                Float dig = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
                float maxH = dig != null ? Math.max(1f, dig) : 1f;
                extraGlZoom = relZoom > maxH ? Math.min(20f, relZoom / maxH) : 1f;
            }
        }
        boolean torchOn = flashSupported && (Camera.Parameters.FLASH_MODE_TORCH.equals(currentFlashMode)
                || (isVideo && Camera.Parameters.FLASH_MODE_ON.equals(currentFlashMode)));
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        builder.set(CaptureRequest.FLASH_MODE, torchOn ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
    }

    private void updateRepeatingRequest() {
        if (destroyed || captureSession == null || previewBuilder == null) return;
        try {
            applyRepeatingDefaults(previewBuilder);
            captureSession.setRepeatingRequest(previewBuilder.build(), null, bgHandler);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public boolean takePicture(final File path, final boolean ignoreOrientation, final Utilities.Callback<Integer> callback) {
        if (destroyed || cameraDevice == null || captureSession == null || imageReader == null || bgHandler == null) {
            return false;
        }
        pendingPhotoFile = path;
        pendingPhotoIgnoreOrientation = ignoreOrientation;
        pendingPhotoCallback = callback;
        bgHandler.post(() -> {
            if (destroyed || cameraDevice == null || captureSession == null || imageReader == null) return;
            try {
                CaptureRequest.Builder capBuilder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                capBuilder.addTarget(imageReader.getSurface());
                capBuilder.addTarget(previewSurface);
                capBuilder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                if (characteristics != null) {
                    float relZoom = computeRelativeSensorZoom(currentZoomRatio);
                    Range<Float> zRange = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                    if (zRange != null) {
                        capBuilder.set(CaptureRequest.CONTROL_ZOOM_RATIO,
                                Math.max(zRange.getLower(), Math.min(zRange.getUpper(), relZoom)));
                    }
                }
                int captureRot = computeJpegOrientation();
                capBuilder.set(CaptureRequest.JPEG_ORIENTATION, captureRot);
                capBuilder.set(CaptureRequest.JPEG_QUALITY, (byte) 95);
                if (flashSupported && Camera.Parameters.FLASH_MODE_ON.equals(currentFlashMode)) {
                    capBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH);
                } else if (flashSupported && Camera.Parameters.FLASH_MODE_AUTO.equals(currentFlashMode)) {
                    capBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH);
                } else {
                    capBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                }
                captureSession.capture(capBuilder.build(), null, bgHandler);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
        return true;
    }

    private void handleCapturedImage(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image == null) return;
            ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            byte[] data = new byte[buffer.remaining()];
            buffer.get(data);

            final File path = pendingPhotoFile;
            final boolean ignoreOrient = pendingPhotoIgnoreOrientation;
            final Utilities.Callback<Integer> cb = pendingPhotoCallback;
            pendingPhotoFile = null;
            pendingPhotoCallback = null;
            if (path == null) return;

            int orientation = 0;
            Bitmap bitmap = null;
            int size = (int) (AndroidUtilities.getPhotoSize() / AndroidUtilities.density);
            String key = String.format(Locale.US, "%s@%d_%d", Utilities.MD5(path.getAbsolutePath()), size, size);
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inPurgeable = true;
                bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            try {
                orientation = CameraController.getOrientation(data);
                if (isFrontface && flipFront && bitmap != null) {
                    Matrix matrix = new Matrix();
                    if (!ignoreOrient && orientation != -1) {
                        matrix.setRotate(orientation);
                    }
                    orientation = 0;
                    matrix.postScale(-1, 1);
                    Bitmap scaled = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
                    if (scaled != bitmap) bitmap.recycle();
                    try (FileOutputStream os = new FileOutputStream(path)) {
                        scaled.compress(Bitmap.CompressFormat.JPEG, 85, os);
                        os.flush();
                    }
                    ImageLoader.getInstance().putImageToCache(new BitmapDrawable(scaled), key, false);
                    if (cb != null) {
                        final int finalOrient = orientation;
                        AndroidUtilities.runOnUIThread(() -> cb.run(finalOrient));
                    }
                    return;
                }
                if (extraGlZoom > 1.01f && bitmap != null) {
                    int bw = bitmap.getWidth();
                    int bh = bitmap.getHeight();
                    int cw = Math.max(16, Math.round(bw / extraGlZoom));
                    int ch = Math.max(16, Math.round(bh / extraGlZoom));
                    int cl = Math.max(0, (bw - cw) / 2);
                    int ct = Math.max(0, (bh - ch) / 2);
                    Bitmap cropped = Bitmap.createBitmap(bitmap, cl, ct, Math.min(cw, bw - cl), Math.min(ch, bh - ct));
                    if (cropped != bitmap) {
                        bitmap.recycle();
                        bitmap = cropped;
                    }
                    try (FileOutputStream os = new FileOutputStream(path)) {
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, os);
                        os.flush();
                    }
                    ImageLoader.getInstance().putImageToCache(new BitmapDrawable(bitmap), key, false);
                    if (cb != null) {
                        final int finalOrient = orientation;
                        AndroidUtilities.runOnUIThread(() -> cb.run(finalOrient));
                    }
                    return;
                }
                try (FileOutputStream os = new FileOutputStream(path)) {
                    os.write(data);
                    os.flush();
                }
                if (bitmap != null) {
                    ImageLoader.getInstance().putImageToCache(new BitmapDrawable(bitmap), key, false);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            if (cb != null) {
                final int finalOrient = orientation;
                AndroidUtilities.runOnUIThread(() -> cb.run(finalOrient));
            }
        } catch (Throwable e) {
            FileLog.e(e);
        } finally {
            if (image != null) {
                try { image.close(); } catch (Throwable ignore) {}
            }
        }
    }

    public void setZoom(float normalized) {
        float n = Math.max(0f, Math.min(1f, normalized));
        float r = 1f + n * Math.max(0f, maxZoomRatio - 1f);
        setZoomRatio(r);
    }

    private float computeRelativeSensorZoom(float uiZoom) {
        return uiZoom;
    }

    public void setZoomRatio(float ratio) {
        currentZoomRatio = Math.max(minZoomRatio, Math.min(maxZoomRatio, ratio));
        if (bgHandler != null && !destroyed) {
            bgHandler.post(() -> {
                if (destroyed) return;
                updateRepeatingRequest();
            });
        }
    }

    @SuppressLint("MissingPermission")
    private void switchBackLens(boolean toTele) {
        if (destroyed || cameraManager == null || previewSurface == null) return;
        String nextId = toTele && teleInfo != null ? teleInfo.cameraId : wideCamera2Id;
        CameraCharacteristics nextChars = toTele && teleInfo != null ? teleInfo.characteristics : wideCharacteristics;
        if (nextId == null || nextChars == null || nextId.equals(camera2Id)) {
            updateRepeatingRequest();
            return;
        }
        switchingLens = true;
        usingTele = toTele;
        camera2Id = nextId;
        characteristics = nextChars;
        Integer sensor = nextChars.get(CameraCharacteristics.SENSOR_ORIENTATION);
        if (sensor != null) sensorOrientation = sensor;
        reopenLensOnExistingSurface();
    }

    @SuppressLint("MissingPermission")
    private void reopenLensOnExistingSurface() {
        if (destroyed || cameraManager == null || camera2Id == null || previewSurface == null) {
            switchingLens = false;
            return;
        }
        try {
            if (bgHandler != null) {
                bgHandler.removeCallbacks(reopenTimeoutRunnable);
            }
            if (captureSession != null) {
                try { captureSession.close(); } catch (Throwable ignore) {}
                captureSession = null;
            }
            if (imageReader != null) {
                try { imageReader.close(); } catch (Throwable ignore) {}
                imageReader = null;
            }
            if (cameraDevice != null) {
                pendingReopenAfterClose = true;
                CameraDevice closingDev = cameraDevice;
                cameraDevice = null;
                android.util.Log.i("PixelGramCam", "Camera2Session closing " + closingDev.getId() + " before opening " + camera2Id);
                try { closingDev.close(); } catch (Throwable ignore) {}
                if (bgHandler != null) {
                    bgHandler.postDelayed(reopenTimeoutRunnable, 450);
                }
                return;
            }
            pendingReopenAfterClose = false;
            openSelectedCameraAfterClose();
        } catch (Throwable e) {
            switchingLens = false;
            pendingReopenAfterClose = false;
            FileLog.e(e);
            handleOpenFailure(e.getMessage());
        }
    }

    @SuppressLint("MissingPermission")
    private void openSelectedCameraAfterClose() {
        if (destroyed || cameraManager == null || camera2Id == null || previewSurface == null) {
            switchingLens = false;
            return;
        }
        try {
            if (imageReader != null) {
                try { imageReader.close(); } catch (Throwable ignore) {}
                imageReader = null;
            }
            android.util.Size[] jpegSizes = null;
            StreamConfigurationMap map = characteristics != null ? characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) : null;
            if (map != null) jpegSizes = map.getOutputSizes(ImageFormat.JPEG);
            int picW = pictureSize != null ? pictureSize.getWidth() : 1920;
            int picH = pictureSize != null ? pictureSize.getHeight() : 1080;
            if (jpegSizes != null && jpegSizes.length > 0) {
                android.util.Size chosen = pickBestJpegSize(jpegSizes, picW, picH);
                picW = chosen.getWidth();
                picH = chosen.getHeight();
            }
            imageReader = ImageReader.newInstance(picW, picH, ImageFormat.JPEG, 2);
            imageReader.setOnImageAvailableListener(this::handleCapturedImage, bgHandler);

            android.util.Log.i("PixelGramCam", "Camera2Session opening lens id=" + camera2Id + " (usingTele=" + usingTele + ")");
            cameraManager.openCamera(camera2Id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice device) {
                    switchingLens = false;
                    if (destroyed) {
                        device.close();
                        return;
                    }
                    android.util.Log.i("PixelGramCam", "Camera2Session lens onOpened id=" + device.getId() + " (usingTele=" + usingTele + ")");
                    cameraDevice = device;
                    createCaptureSessionInternal();
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice device) {
                    switchingLens = false;
                    if (cameraDevice == device) cameraDevice = null;
                    try { device.close(); } catch (Throwable ignore) {}
                }

                @Override
                public void onError(@NonNull CameraDevice device, int error) {
                    switchingLens = false;
                    android.util.Log.e("PixelGramCam", "Camera2Session lens onError id=" + device.getId() + " err=" + error);
                    if (cameraDevice == device) cameraDevice = null;
                    try { device.close(); } catch (Throwable ignore) {}
                    handleOpenFailure("Lens switch CameraDevice.onError " + error);
                }

                @Override
                public void onClosed(@NonNull CameraDevice device) {
                    if (pendingReopenAfterClose && !destroyed && bgHandler != null) {
                        pendingReopenAfterClose = false;
                        bgHandler.removeCallbacks(reopenTimeoutRunnable);
                        android.util.Log.i("PixelGramCam", "Camera2Session lens closed (" + device.getId() + "), opening " + camera2Id);
                        openSelectedCameraAfterClose();
                    }
                }
            }, bgHandler);
        } catch (Throwable e) {
            switchingLens = false;
            pendingReopenAfterClose = false;
            android.util.Log.e("PixelGramCam", "Camera2Session openSelectedCameraAfterClose failed: " + e.getMessage());
            FileLog.e(e);
            handleOpenFailure(e.getMessage());
        }
    }

    public float getMinZoomRatio() {
        return minZoomRatio;
    }

    public float getMaxZoomRatio() {
        return maxZoomRatio;
    }

    public float getZoomRatio() {
        return currentZoomRatio;
    }

    public void setCurrentFlashMode(String mode) {
        currentFlashMode = mode;
        SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("camera", Activity.MODE_PRIVATE);
        prefs.edit().putString(isFrontface ? "flashMode_front" : "flashMode", mode).apply();
        if (bgHandler != null && !destroyed) {
            bgHandler.post(this::updateRepeatingRequest);
        }
    }

    public String getCurrentFlashMode() {
        return currentFlashMode;
    }

    public String getNextFlashMode() {
        for (int a = 0; a < availableFlashModes.size(); a++) {
            if (availableFlashModes.get(a).equals(currentFlashMode)) {
                return a < availableFlashModes.size() - 1 ? availableFlashModes.get(a + 1) : availableFlashModes.get(0);
            }
        }
        return currentFlashMode;
    }

    public void onStartRecord() {
        isVideo = true;
        if (bgHandler != null && !destroyed) {
            bgHandler.post(this::updateRepeatingRequest);
        }
    }

    public void stopVideoRecording() {
        isVideo = false;
        if (bgHandler != null && !destroyed) {
            bgHandler.post(this::updateRepeatingRequest);
        }
    }

    public void startPreview() {
        if (bgHandler != null && !destroyed) {
            bgHandler.post(this::updateRepeatingRequest);
        }
    }

    public void stopPreview() {
        if (bgHandler != null && captureSession != null) {
            bgHandler.post(() -> {
                try {
                    if (captureSession != null) captureSession.stopRepeating();
                } catch (Throwable ignore) {}
            });
        }
    }

    public void focusToRect(Rect focusRect, Rect meteringRect) {
        if (destroyed || captureSession == null || previewBuilder == null || characteristics == null || bgHandler == null) {
            return;
        }
        bgHandler.post(() -> {
            if (destroyed || captureSession == null || previewBuilder == null) return;
            try {
                Rect active = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
                if (active == null) return;
                MeteringRectangle afRect = mapRectToActiveArray(focusRect, active);
                MeteringRectangle aeRect = mapRectToActiveArray(meteringRect, active);
                Integer maxAf = characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
                Integer maxAe = characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE);
                if (maxAf != null && maxAf > 0) {
                    previewBuilder.set(CaptureRequest.CONTROL_AF_REGIONS, new MeteringRectangle[]{afRect});
                }
                if (maxAe != null && maxAe > 0) {
                    previewBuilder.set(CaptureRequest.CONTROL_AE_REGIONS, new MeteringRectangle[]{aeRect});
                }
                previewBuilder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START);
                captureSession.capture(previewBuilder.build(), null, bgHandler);
                previewBuilder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
                captureSession.setRepeatingRequest(previewBuilder.build(), null, bgHandler);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private MeteringRectangle mapRectToActiveArray(Rect r, Rect active) {
        int left = Math.round(((r.left + 1000f) / 2000f) * active.width());
        int top = Math.round(((r.top + 1000f) / 2000f) * active.height());
        int right = Math.round(((r.right + 1000f) / 2000f) * active.width());
        int bottom = Math.round(((r.bottom + 1000f) / 2000f) * active.height());
        left = Math.max(0, Math.min(active.width() - 2, left));
        top = Math.max(0, Math.min(active.height() - 2, top));
        int w = Math.max(1, Math.min(active.width() - left, right - left));
        int h = Math.max(1, Math.min(active.height() - top, bottom - top));
        return new MeteringRectangle(left, top, w, h, MeteringRectangle.METERING_WEIGHT_MAX - 1);
    }

    public void updateRotation() {
        try {
            WindowManager wm = (WindowManager) ApplicationLoader.applicationContext.getSystemService(Context.WINDOW_SERVICE);
            int rot = wm != null ? wm.getDefaultDisplay().getRotation() : Surface.ROTATION_0;
            int deg = 0;
            switch (rot) {
                case Surface.ROTATION_90: deg = 90; break;
                case Surface.ROTATION_180: deg = 180; break;
                case Surface.ROTATION_270: deg = 270; break;
            }
            displayOrientation = deg;
            // Camera2 BufferQueue -> SurfaceTexture transform matrix aligns frames to natural display rotation 0,
            // so worldAngle for CameraView is counter-rotation for non-0 display rotations.
            worldAngle = (360 - deg) % 360;
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private int computeJpegOrientation() {
        int deviceDeg = 0;
        if (jpegOrientation != OrientationEventListener.ORIENTATION_UNKNOWN) {
            deviceDeg = jpegOrientation;
        } else {
            deviceDeg = (360 - displayOrientation) % 360;
        }
        // Matches CameraSession / Android Camera2 official formula:
        // Front camera mirrors horizontally, so subtract deviceDeg; rear adds deviceDeg.
        if (isFrontface) {
            return (sensorOrientation - deviceDeg + 360) % 360;
        } else {
            return (sensorOrientation + deviceDeg) % 360;
        }
    }

    public void setInitied() {
        initied = true;
    }

    public boolean isInitied() {
        return initied;
    }

    public int getWorldAngle() {
        return worldAngle;
    }

    public int getCurrentOrientation() {
        return displayOrientation;
    }

    public int getDisplayOrientation() {
        return displayOrientation;
    }

    public void setFlipFront(boolean flip) {
        flipFront = flip;
    }

    public boolean isSameTakePictureOrientation() {
        return true;
    }

    public void setOptimizeForBarcode(boolean optimize) {
    }

    public void destroy(boolean async, final Runnable beforeDestroy, final Runnable afterDestroy) {
        destroyed = true;
        initied = false;
        pendingReopenAfterClose = false;
        if (orientationEventListener != null) {
            try { orientationEventListener.disable(); } catch (Throwable ignore) {}
            orientationEventListener = null;
        }
        final CountDownLatch latch = async ? null : new CountDownLatch(1);
        Handler h = bgHandler;
        if (h != null) {
            h.removeCallbacks(reopenTimeoutRunnable);
            h.post(() -> {
                if (beforeDestroy != null) beforeDestroy.run();
                try { if (captureSession != null) captureSession.close(); } catch (Throwable ignore) {}
                captureSession = null;
                try { if (cameraDevice != null) cameraDevice.close(); } catch (Throwable ignore) {}
                cameraDevice = null;
                try { if (imageReader != null) imageReader.close(); } catch (Throwable ignore) {}
                imageReader = null;
                try { if (previewSurface != null) previewSurface.release(); } catch (Throwable ignore) {}
                previewSurface = null;
                if (bgThread != null) {
                    try { bgThread.quitSafely(); } catch (Throwable ignore) {}
                    bgThread = null;
                    bgHandler = null;
                }
                if (latch != null) latch.countDown();
                if (afterDestroy != null) AndroidUtilities.runOnUIThread(afterDestroy);
            });
            if (latch != null) {
                try { latch.await(); } catch (InterruptedException ignore) {}
            }
        } else {
            if (beforeDestroy != null) beforeDestroy.run();
            if (afterDestroy != null) AndroidUtilities.runOnUIThread(afterDestroy);
        }
    }

    private void ensureBgThread() {
        if (bgThread == null) {
            bgThread = new HandlerThread("PixelCamera2");
            bgThread.start();
            bgHandler = new Handler(bgThread.getLooper());
        }
    }

    private static android.util.Size pickBestJpegSize(android.util.Size[] sizes, int targetW, int targetH) {
        android.util.Size best = sizes[0];
        long targetArea = (long) targetW * targetH;
        long bestDiff = Long.MAX_VALUE;
        for (android.util.Size s : sizes) {
            long area = (long) s.getWidth() * s.getHeight();
            if (area > 12_000_000L) continue;
            long diff = Math.abs(area - targetArea);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = s;
            }
        }
        return best;
    }

    private static boolean containsInt(int[] arr, int target) {
        if (arr == null) return false;
        for (int v : arr) if (v == target) return true;
        return false;
    }

    private static int roundOrientation(int orientation, int orientationHistory) {
        boolean changeOrientation;
        if (orientationHistory == OrientationEventListener.ORIENTATION_UNKNOWN) {
            changeOrientation = true;
        } else {
            int dist = Math.abs(orientation - orientationHistory);
            dist = Math.min(dist, 360 - dist);
            changeOrientation = dist >= 45 + 5;
        }
        if (changeOrientation) {
            return ((orientation + 45) / 90 * 90) % 360;
        }
        return orientationHistory;
    }
}
