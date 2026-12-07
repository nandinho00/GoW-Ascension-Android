package com.nandogaming.ascension.diagnostics;

import android.app.Activity;
import android.graphics.SurfaceTexture;
import android.os.Bundle;
import android.os.Debug;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PresentationActivity extends Activity
        implements TextureView.SurfaceTextureListener {
    static { System.loadLibrary("diag_presentation"); }

    private static native boolean open(Surface surface);
    private static native int frame(int argb);
    private static native long allocated();
    private static native void close();

    // Also serializes teardown with a new Activity during rotation.
    private static final ExecutorService RENDERER = Executors.newSingleThreadExecutor();
    private volatile int generation;
    private boolean resumed;
    private SurfaceTexture texture;
    private TextView metrics;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            layout.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        metrics = new TextView(this);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        metrics.setPadding(padding, padding, padding, padding);
        metrics.setText("Vulkan RSX · 780 × 360");
        layout.addView(metrics);
        TextureView preview = new TextureView(this);
        preview.setSurfaceTextureListener(this);
        layout.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(layout);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        restart();
    }

    @Override protected void onPause() {
        resumed = false;
        generation++;
        super.onPause();
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture value, int width, int height) {
        texture = value;
        restart();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture value, int width, int height) {
        restart();
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture value) {
        texture = null;
        generation++;
        // Retain the texture until the worker has destroyed its Vulkan surface.
        RENDERER.execute(value::release);
        return false;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture value) { }

    private void restart() {
        int ticket = ++generation;
        SurfaceTexture target = texture;
        if (resumed && target != null) RENDERER.execute(() -> render(ticket, target));
    }

    private void report(int ticket, String value) {
        runOnUiThread(() -> {
            if (ticket == generation) metrics.setText(value);
        });
    }

    private void render(int ticket, SurfaceTexture target) {
        if (ticket != generation) return;
        Surface surface = new Surface(target);
        try {
            report(ticket, "Inicializando superfície Vulkan · 780 × 360");
            if (!open(surface)) {
                String failure = "Falha ao iniciar Vulkan, superfície ou swapchain.";
                record(failure);
                report(ticket, failure);
                return;
            }
            record("Sessão iniciada · 780 × 360 · driver do sistema");
            long total = 0;
            try {
                long begin = SystemClock.elapsedRealtimeNanos();
                long sample = begin;
                long frameTime = 0;
                int presented = 0;
                while (ticket == generation) {
                    long start = SystemClock.elapsedRealtimeNanos();
                    int green = (int) (128 + 110 * Math.sin((start - begin) * 3e-9));
                    int verdict = frame(0xff2000a0 | green << 8);
                    long end = SystemClock.elapsedRealtimeNanos();
                    if (ticket != generation) break;
                    if (verdict < 0) {
                        record("Falha ao apresentar quadro Vulkan.");
                        report(ticket, "Falha ao apresentar quadro Vulkan.");
                        break;
                    }
                    if (verdict > 0) {
                        presented++;
                        total++;
                        frameTime += end - start;
                    }
                    if (end - sample >= 1_000_000_000L) {
                        double fps = presented * 1e9 / (end - sample);
                        String interval = presented == 0 ? "—"
                            : String.format(Locale.ROOT, "%.2f ms", frameTime / (presented * 1e6));
                        report(ticket, String.format(Locale.ROOT,
                            "RSX Vulkan · 780 × 360\n%.1f FPS de apresentação · CPU %s/quadro\n"
                                + "Vulkan %.1f MiB alocados · Processo %.1f MiB PSS",
                            fps, interval, allocated() / 1048576.0, Debug.getPss() / 1024.0));
                        sample = end;
                        presented = 0;
                        frameTime = 0;
                    }
                    if (verdict == 0) SystemClock.sleep(16);
                }
            } finally {
                close();
                record("Sessão encerrada · " + total + " apresentações aceitas.");
            }
        } finally {
            surface.release();
        }
    }
    private void record(String message) {
        try {
            Files.write(getFilesDir().toPath().resolve("runtime-test.log"),
                (Instant.now() + " [Vulkan WSI] " + message + "\n").getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException error) {
            android.util.Log.e("AscensionWSI", "Falha ao gravar diagnóstico", error);
        }
    }

}
