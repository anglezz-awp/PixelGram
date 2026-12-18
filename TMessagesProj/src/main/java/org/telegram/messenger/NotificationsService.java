/*
 * This is the source code of Telegram for Android v. 1.3.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.messenger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.LaunchActivity;

public class NotificationsService extends Service {

    private static final int FOREGROUND_ID = 99001;
    private static final String CHANNEL_ID = "pixelgram_push_keepalive";

    @Override
    public void onCreate() {
        super.onCreate();
        ensureForeground();
        ApplicationLoader.postInitApplication();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ensureForeground();
        return START_STICKY;
    }

    private void ensureForeground() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            PixelGramConfig.load();
            boolean ru = PixelGramUiHelper.isRu();
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID,
                        ru ? "Фоновая служба уведомлений" : "Push Keep-Alive Service",
                        NotificationManager.IMPORTANCE_MIN
                );
                ch.setShowBadge(false);
                ch.enableLights(false);
                ch.enableVibration(false);
                ch.setSound(null, null);
                nm.createNotificationChannel(ch);
            }
            Intent launchIntent = new Intent(this, LaunchActivity.class);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(
                    this, 0, launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            int themedColor = NotificationsController.getThemedNotificationColor();
            NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.notification)
                    .setColor(themedColor)
                    .setContentTitle("PixelGram")
                    .setContentText(ru ? "Ожидание уведомлений" : "Waiting for notifications")
                    .setPriority(NotificationCompat.PRIORITY_MIN)
                    .setOngoing(true)
                    .setSilent(true)
                    .setShowWhen(false)
                    .setContentIntent(pi);

            Notification notification = builder.build();
            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0;
            ServiceCompat.startForeground(this, FOREGROUND_ID, notification, type);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void refreshIfEnabled(Context ctx) {
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            SharedPreferences preferences = MessagesController.getGlobalNotificationsSettings();
            if (preferences.getBoolean("pushService", true)) {
                Intent intent = new Intent(ctx, NotificationsService.class);
                ContextCompat.startForegroundService(ctx, intent);
            }
        } catch (Throwable ignore) {}
    }

    private static Bitmap buildThemedIconBitmap(Context ctx, int bgColor) {
        try {
            int size = AndroidUtilities.dp(48);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(bgColor | 0xFF000000);
            float r = size / 2f;
            canvas.drawCircle(r, r, r, p);

            Drawable d = ContextCompat.getDrawable(ctx, R.drawable.notification);
            if (d != null) {
                d = d.mutate();
                double lum = (0.299 * Color.red(bgColor) + 0.587 * Color.green(bgColor) + 0.114 * Color.blue(bgColor)) / 255.0;
                int fg = lum > 0.62 ? 0xFF1A1A1A : Color.WHITE;
                d.setColorFilter(new PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN));
                int pad = Math.round(size * 0.24f);
                d.setBounds(pad, pad, size - pad, size - pad);
                d.draw(canvas);
            }
            return bmp;
        } catch (Throwable e) {
            return null;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        SharedPreferences preferences = MessagesController.getGlobalNotificationsSettings();
        if (preferences.getBoolean("pushService", true)) {
            Intent intent = new Intent("org.telegram.start");
            intent.setPackage(getPackageName());
            sendBroadcast(intent);
        }
    }
}
