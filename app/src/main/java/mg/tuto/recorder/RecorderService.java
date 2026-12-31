package mg.tuto.recorder;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class RecorderService extends Service {
    static boolean running = false;
    private static final String STOP = "stop";

    private WindowManager wm;
    private MediaProjection projection;
    private VirtualDisplay display;
    private MediaRecorder recorder;
    private ParcelFileDescriptor file;
    private Uri uri;
    private boolean recording, paused;

    private DrawView drawView;
    private LinearLayout bar, panel;
    private TextView bubble, pauseButton, quickUndo, countdown;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams drawParams, barParams;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        running = true;
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        try {
            goForeground(mic);
            MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
            projection = m.getMediaProjection(intent.getIntExtra("code", Activity.RESULT_CANCELED),
                    (Intent) intent.getParcelableExtra("data"));
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    stopSelf();
                }
            }, new Handler(Looper.getMainLooper()));
            prepareRecording(mic);
            showCountdown();
        } catch (Exception e) {
            Toast.makeText(this, "Tsy nety: " + e.getMessage(), Toast.LENGTH_LONG).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void goForeground(boolean mic) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("rec", "Enregistrement",
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, RecorderService.class).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "rec")
                .setSmallIcon(R.drawable.icon)
                .setContentTitle("Mandeha ny enregistrement")
                .addAction(new Notification.Action.Builder(null, "STOP", stop).build())
                .setOngoing(true)
                .build();
        int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
        if (mic && Build.VERSION.SDK_INT >= 30) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        startForeground(1, n, type);
    }

    private void prepareRecording(boolean mic) throws Exception {
        DisplayMetrics dm = new DisplayMetrics();
        getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(dm);
        // Keep the screen ratio, limit the long side to 1920, use multiples of 16.
        float scale = Math.min(1f, 1920f / Math.max(dm.widthPixels, dm.heightPixels));
        int w = Math.round(dm.widthPixels * scale) / 16 * 16;
        int h = Math.round(dm.heightPixels * scale) / 16 * 16;

        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, "tuto_" + System.currentTimeMillis() + ".mp4");
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/TutoRecorder");
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        file = getContentResolver().openFileDescriptor(uri, "rw");

        recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
        if (mic) recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        recorder.setOutputFile(file.getFileDescriptor());
        recorder.setVideoSize(w, h);
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        recorder.setVideoEncodingBitRate(8_000_000);
        recorder.setVideoFrameRate(30);
        if (mic) {
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(128_000);
            recorder.setAudioSamplingRate(44_100);
        }
        recorder.prepare();
        display = projection.createVirtualDisplay("tuto", w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, recorder.getSurface(), null, null);
    }

    private void showCountdown() {
        wm = getSystemService(WindowManager.class);
        countdown = button("1", 0xCC212121);
        countdown.setTextSize(64);
        WindowManager.LayoutParams p = params(dp(140), dp(140));
        p.gravity = Gravity.CENTER;
        wm.addView(countdown, p);
        handler.postDelayed(() -> countdown.setText("2"), 1000);
        handler.postDelayed(() -> countdown.setText("3"), 2000);
        handler.postDelayed(() -> wm.removeView(countdown), 3000);
        // Short delay so that the number is not visible in the video.
        handler.postDelayed(this::beginRecording, 3300);
    }

    private void beginRecording() {
        try {
            recorder.start();
            recording = true;
            showOverlay();
        } catch (Exception e) {
            Toast.makeText(this, "Tsy nety: " + e.getMessage(), Toast.LENGTH_LONG).show();
            stopSelf();
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private WindowManager.LayoutParams params(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    private void showOverlay() {
        drawView = new DrawView(this);
        drawParams = params(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            drawParams.setFitInsetsTypes(0);
            drawParams.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        setTouchThrough(true);
        wm.addView(drawView, drawParams);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bubble = button("●", 0x99E53935);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setVisibility(View.GONE);

        row(tool("✏", DrawView.BRUSH), tool("▢", DrawView.RECT),
                tool("◯", DrawView.CIRCLE), tool("➜", DrawView.ARROW));
        row(colour(0xFFE53935), colour(0xFFFFEB3B), colour(0xFF43A047), colour(0xFF1E88E5));

        TextView hand = action("✋", () -> {
            setTouchThrough(true);
            wm.updateViewLayout(drawView, drawParams);
            bubble.setText("●");
            collapse();
        });
        TextView undo = action("↶", this::undoKeepingTool);
        TextView clear = action("✖", () -> drawView.clear());
        row(hand, undo, clear);

        pauseButton = action("❚❚", this::togglePause);
        TextView stop = action("■", () -> stopSelf());
        row(pauseButton, stop);

        bar.addView(bubble, new LinearLayout.LayoutParams(dp(48), dp(48)));
        // Small arrow, visible as soon as something is drawn: tap = undo, long press = clear all.
        quickUndo = action("↩", this::undoKeepingTool);
        quickUndo.setOnLongClickListener(v -> {
            drawView.clear();
            wm.updateViewLayout(drawView, drawParams);
            return true;
        });
        quickUndo.setVisibility(View.INVISIBLE);
        drawView.onChange = () -> quickUndo.setVisibility(drawView.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(dp(40), dp(40));
        small.setMargins(dp(4), dp(6), 0, dp(4));
        bar.addView(quickUndo, small);
        // Explicit WRAP_CONTENT: otherwise the panel is squeezed to the width of the round button.
        bar.addView(panel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        barParams = params(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        barParams.x = dp(8);
        barParams.y = dp(120);
        makeDraggable();
        wm.addView(bar, barParams);
    }

    private void setTouchThrough(boolean through) {
        if (through) {
            drawParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            // Android 12+ blocks touches under overlays that are more than 80% opaque.
            drawParams.alpha = 0.8f;
        } else {
            drawParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            drawParams.alpha = 1f;
        }
    }

    private TextView button(String label, int background) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(20);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(background);
        t.setBackground(g);
        return t;
    }

    private TextView action(String label, Runnable r) {
        TextView t = button(label, 0xCC212121);
        t.setOnClickListener(v -> r.run());
        return t;
    }

    private TextView tool(String label, int tool) {
        return action(label, () -> {
            drawView.tool = tool;
            setTouchThrough(false);
            wm.updateViewLayout(drawView, drawParams);
            bubble.setText(label);
            collapse();
        });
    }

    private TextView colour(int c) {
        TextView t = button("", c);
        t.setOnClickListener(v -> {
            drawView.color = c;
            collapse();
        });
        return t;
    }

    private void row(View... views) {
        LinearLayout r = new LinearLayout(this);
        for (View v : views) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(44), dp(44));
            p.setMargins(dp(3), dp(3), dp(3), dp(3));
            r.addView(v, p);
        }
        panel.addView(r, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    // Removing a drawing must not change the mode: re-apply the current window settings.
    private void undoKeepingTool() {
        drawView.undo();
        wm.updateViewLayout(drawView, drawParams);
    }

    private void collapse() {
        panel.setVisibility(View.GONE);
    }

    private void togglePause() {
        if (!recording) return;
        if (paused) recorder.resume();
        else recorder.pause();
        paused = !paused;
        pauseButton.setText(paused ? "▶" : "❚❚");
        collapse();
    }

    private void makeDraggable() {
        bubble.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int x, y;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        x = barParams.x;
                        y = barParams.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) moved = true;
                        if (moved) {
                            barParams.x = x + (int) dx;
                            barParams.y = y + (int) dy;
                            wm.updateViewLayout(bar, barParams);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            panel.setVisibility(panel.getVisibility() == View.GONE
                                    ? View.VISIBLE : View.GONE);
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (countdown != null && countdown.isAttachedToWindow()) wm.removeView(countdown);
        if (drawView != null && drawView.isAttachedToWindow()) wm.removeView(drawView);
        if (bar != null && bar.isAttachedToWindow()) wm.removeView(bar);
        boolean saved = false;
        if (recording) {
            recording = false;
            try {
                recorder.stop();
                saved = true;
            } catch (RuntimeException ignored) {
                // Stopped before any frame was written.
            }
        }
        if (recorder != null) recorder.release();
        if (display != null) display.release();
        if (projection != null) projection.stop();
        try {
            if (file != null) file.close();
        } catch (java.io.IOException ignored) {
        }
        if (uri != null) {
            if (saved) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.IS_PENDING, 0);
                getContentResolver().update(uri, v, null, null);
                Toast.makeText(this, "Voatahiry ao amin'ny Movies/TutoRecorder", Toast.LENGTH_LONG).show();
            } else {
                getContentResolver().delete(uri, null, null);
            }
        }
        super.onDestroy();
    }
}
