package com.nandogaming.ascension.diagnostics;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.Formatter;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class MainActivity extends Activity {
    static { System.loadLibrary("diag_device"); }

    private static native long pageSize();
    private static native int cpuCount();
    private static native String vulkanInfo();

    private static final int BG = 0xff101319;
    private static final int PANEL = 0xff1a212d;
    private static final int TEXT = 0xffeef2fa;
    private static final int MUTED = 0xffb6c3d7;
    private static final int BLUE = 0xffa4c5ff;
    private static final int GREEN = 0xff83d8ad;
    private static final int WARN = 0xffffc283;
    private static final int RED = 0xffff9a9a;
    private static final int EXPORT_LOG = 40;
    private static final int EXPORT_DIAGNOSTICS = 41;
    private static final int DISPLAY_LIMIT = 32000;

    private static final String[] TESTS = {
        "ps3recomp_boot_smoke", "fiber_switch", "sync_stress", "test_win32_compat",
        "test_spu_sdcrz", "test_spu_int_neon", "test_spu_float_neon", "test_spu_shufb",
        "test_spu_dma_fast", "test_spu_coherency"
    };

    private static final String[] GRAPHICS = {
        "clear", "draw", "tex", "tex-io", "shader", "depth", "mip", "rtt", "quads",
        "depthtex", "mrt", "mrt-a", "cube", "depthbounds"
    };
    private static final String GRAPHICS_PREFIX = "RSX Vulkan · ";

    private enum Status {
        PASS(GREEN), FAIL(RED), TIMEOUT(WARN), CRASH(RED), ERRO(WARN), UNSUPPORTED(WARN);
        final int color;
        Status(int color) { this.color = color; }
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService watchdog = Executors.newSingleThreadExecutor();
    private final Object processLock = new Object();
    private final List<Button> buttons = new ArrayList<>();
    private final TextView[] results = new TextView[TESTS.length + GRAPHICS.length];
    private final StringBuilder preview = new StringBuilder();
    private volatile boolean closed;
    private Process runningProcess;
    private TextView device, summary, output;
    private ProgressBar progress;
    private ImageView graphicsFrame;
    private Button copy, export, share, exportDiagnostics;
    private Path log;
    private Path frames;
    private SharedPreferences history;
    private String deviceText;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        log = getFilesDir().toPath().resolve("runtime-test.log");
        frames = getFilesDir().toPath().resolve("graphics-frames");
        history = getSharedPreferences("diagnostic-results", MODE_PRIVATE);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(column);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            column.setPadding(dp(20) + bars.left, dp(22) + bars.top, dp(20) + bars.right, dp(28) + bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(scroll);

        TextView title = label("Ascension Runtime Test", 29, TEXT);
        title.setTypeface(null, Typeface.BOLD);
        column.addView(title);
        deviceText = describeDevice();
        device = panel(deviceText + "\nConsultando Vulkan…", 14);
        column.addView(device);
        Button runAll = button("Executar todos os testes de runtime");
        runAll.setTextColor(BLUE);
        buttons.add(runAll);
        column.addView(runAll);
        runAll.setOnClickListener(view -> start(TESTS.clone()));
        Button runCombined = button("Executar runtime e gráficos");
        buttons.add(runCombined);
        column.addView(runCombined);
        runCombined.setOnClickListener(view -> start(Stream.concat(Arrays.stream(TESTS),
            Arrays.stream(graphicsTests())).toArray(String[]::new)));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(TESTS.length);
        column.addView(progress);
        summary = label("Nenhum teste executado", 15, MUTED);
        column.addView(summary);

        for (int i = 0; i < TESTS.length; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundColor(PANEL);
            row.setPadding(dp(12), dp(5), dp(12), dp(5));
            LinearLayout.LayoutParams rowLayout = new LinearLayout.LayoutParams(-1, -2);
            rowLayout.topMargin = dp(7);
            column.addView(row, rowLayout);
            Button run = button(TESTS[i]);
            run.setContentDescription("Executar " + TESTS[i]);
            run.setOnClickListener(view -> start(new String[]{TESTS[index]}));
            row.addView(run);
            buttons.add(run);
            results[i] = label("Aguardando", 13, MUTED);
            row.addView(results[i]);
        }

        column.addView(label("Testes gráficos · Vulkan RSX", 19, TEXT));
        Button runGraphics = button("Executar todos os testes gráficos");
        buttons.add(runGraphics);
        column.addView(runGraphics);
        runGraphics.setOnClickListener(view -> start(graphicsTests()));
        Button presentation = button("Abrir apresentação Vulkan · 780 × 360");
        buttons.add(presentation);
        column.addView(presentation);
        presentation.setOnClickListener(view -> worker.execute(() -> {
            try {
                appendLog("\n" + Instant.now() + " [Vulkan WSI] Solicitando abrir apresentação\n");
            } catch (IOException error) {
                post(() -> toast("Falha ao gravar início da apresentação"));
            }
            post(() -> startActivity(new Intent(this, PresentationActivity.class)));
        }));
        column.addView(label("Quadros offscreen com leitura de pixels", 14, MUTED));
        graphicsFrame = new ImageView(this);
        graphicsFrame.setAdjustViewBounds(true);
        graphicsFrame.setContentDescription("Quadro renderizado no teste Vulkan RSX");
        graphicsFrame.setVisibility(android.view.View.GONE);
        column.addView(graphicsFrame, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < GRAPHICS.length; i++) {
            String test = GRAPHICS_PREFIX + GRAPHICS[i];
            Button run = button(test);
            run.setOnClickListener(view -> start(new String[]{test}));
            column.addView(run);
            buttons.add(run);
            results[TESTS.length + i] = label("Aguardando", 13, MUTED);
            column.addView(results[TESTS.length + i]);
            Button show = button("Ver quadro salvo · " + GRAPHICS[i]);
            show.setOnClickListener(view -> showSavedFrame(test));
            column.addView(show);
        }

        column.addView(label("Saída nativa", 19, TEXT));
        output = panel("A saída aparece durante a execução.", 12);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextIsSelectable(true);

        copy = button("Copiar log");
        export = button("Exportar log");
        share = button("Compartilhar log");
        column.addView(copy);
        column.addView(export);
        column.addView(share);
        column.addView(output);
        copy.setOnClickListener(view -> copyLog());
        export.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "ascension-runtime-test.txt");
            startActivityForResult(intent, EXPORT_LOG);
        });
        share.setOnClickListener(view -> shareLog());
        exportDiagnostics = button("Exportar log e quadros (ZIP)");
        column.addView(exportDiagnostics);
        exportDiagnostics.setOnClickListener(view -> startActivityForResult(
            new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "ascension-diagnostics.zip"),
            EXPORT_DIAGNOSTICS));
        for (String test : TESTS) restoreResult(test);
        for (String test : graphicsTests()) restoreResult(test);
        enableLogActions(Files.isRegularFile(log));

        worker.execute(() -> {
            String details = vulkanInfo();
            runOnUiThread(() -> {
                if (!closed) {
                    deviceText += "\n" + details;
                    device.setText(deviceText);
                }
            });
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView label(String value, int size, int color) {
        TextView item = new TextView(this);
        item.setTextSize(size);
        item.setTextColor(color);
        item.setText(value);
        item.setPadding(0, dp(6), 0, dp(6));
        return item;
    }

    private TextView panel(String value, int size) {
        TextView item = label(value, size, TEXT);
        item.setBackgroundColor(PANEL);
        item.setPadding(dp(14), dp(12), dp(14), dp(12));
        return item;
    }

    private Button button(String title) {
        Button item = new Button(this);
        item.setAllCaps(false);
        item.setText(title);
        item.setTextColor(TEXT);
        return item;
    }

    private String describeDevice() {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(memory);
        long bytes = pageSize();
        int cores = cpuCount();
        return Build.MANUFACTURER + " " + Build.MODEL
            + "\nAndroid " + Build.VERSION.RELEASE + " · API " + Build.VERSION.SDK_INT
            + "\n" + String.join(", ", Build.SUPPORTED_ABIS) + " · " + (cores > 0 ? cores : "—") + " núcleos disponíveis"
            + "\nRAM " + Formatter.formatFileSize(this, memory.availMem)
            + " disponível de " + Formatter.formatFileSize(this, memory.totalMem)
            + "\nPágina do sistema: " + (bytes > 0 ? bytes + " bytes" : "indisponível");
    }

    private void enableLogActions(boolean enabled) {
        copy.setEnabled(enabled);
        export.setEnabled(enabled);
        share.setEnabled(enabled);
        exportDiagnostics.setEnabled(enabled);
    }

    private void start(String[] selected) {
        buttons.forEach(button -> button.setEnabled(false));
        enableLogActions(false);
        progress.setMax(selected.length);
        progress.setProgress(0);
        preview.setLength(0);
        output.setText("");
        summary.setText("Preparando " + selected.length + " teste(s)…");
        for (String test : selected) setResult(test, "Na fila", MUTED);
        // Capture the device snapshot on the UI thread.
        final String header = deviceText;
        worker.execute(() -> runTests(selected, header));
    }

    private void runTests(String[] selected, String header) {
        int[] counts = new int[Status.values().length];
        try {
            appendLog("\n=== Ascension Runtime Test · " + Instant.now() + " ===\n" + header + "\n");
            for (int i = 0; i < selected.length && !closed; i++) {
                String test = selected[i];
                post(() -> {
                    setResult(test, "Executando", BLUE);
                    summary.setText("Em execução · " + test);
                });
                long start = SystemClock.elapsedRealtime();
                appendLog("\n=== " + test + " ===\n");
                Status status;
                try {
                    status = runOne(test);
                } catch (IOException | InterruptedException error) {
                    appendLog(error + "\n");
                    status = Status.ERRO;
                }
                long ms = SystemClock.elapsedRealtime() - start;
                counts[status.ordinal()]++;
                String result = status.name() + " · " + ms + " ms";
                appendLog(result + "\n");
                final int color = status.color, complete = i + 1;
                history.edit().putString(test, result).putInt(test + ".color", color).apply();
                post(() -> {
                    setResult(test, result, color);
                    progress.setProgress(complete);
                });
            }
            String text = "Resumo · PASS " + counts[0] + " · FAIL " + counts[1]
                + " · TIMEOUT " + counts[2] + " · CRASH " + counts[3] + " · ERRO " + counts[4]
                + " · UNSUPPORTED " + counts[5];
            appendLog("\n" + text + "\n");
            post(() -> summary.setText(text));
        } catch (IOException error) {
            post(() -> summary.setText("Falha ao gravar o log: " + error.getMessage()));
        } finally {
            post(() -> {
                buttons.forEach(button -> button.setEnabled(true));
                enableLogActions(Files.isRegularFile(log));
            });
        }
    }

    private Status runOne(String test) throws IOException, InterruptedException {
        Path temp = Files.createTempDirectory(getCacheDir().toPath(), "fixture-");
        Process process = null;
        try {
            String nativeDir = getApplicationInfo().nativeLibraryDir;
            ArrayList<String> command = new ArrayList<>();
            command.add(new File(nativeDir, "libdiag_runner.so").getPath());
            command.add("120000");
            boolean graphics = test.startsWith(GRAPHICS_PREFIX);
            String executable = graphics ? "ps3recomp_host" : test;
            command.add(new File(nativeDir, "libdiag_" + executable + ".so").getPath());
            if (graphics) {
                command.add("--strict");
                command.add("--frames=2");
                String mode = test.substring(GRAPHICS_PREFIX.length());
                if (!mode.equals("clear")) command.add("--" + mode);
            }
            if (test.equals("ps3recomp_boot_smoke")) {
                try (InputStream fixture = getAssets().open("smoke.elf")) {
                    Files.copy(fixture, temp.resolve("smoke.elf"));
                }
                command.add("smoke.elf");
            }
            synchronized (processLock) {
                if (closed) return Status.ERRO;
                ProcessBuilder builder = new ProcessBuilder(command).directory(temp.toFile())
                    .redirectErrorStream(true);
                builder.environment().put("TMPDIR", temp.toAbsolutePath().toString());
                if (graphics) {
                    builder.environment().put("PS3RECOMP_VK_GUEST_PROGRAMS", "1");
                    builder.environment().put("PS3RECOMP_VK_DUMP", "frame.ppm");
                }
                process = builder.start();
                runningProcess = process;
            }
            Process supervised = process;
            java.util.concurrent.atomic.AtomicBoolean timedOut = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.concurrent.Future<?> guard = watchdog.submit(() -> {
                try {
                    if (!supervised.waitFor(125, TimeUnit.SECONDS)) {
                        timedOut.set(true);
                        supervised.destroyForcibly();
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            });
            try {
                try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                        process.getInputStream(), StandardCharsets.UTF_8))) {
                    char[] buffer = new char[4096];
                    int size;
                    while ((size = lines.read(buffer)) != -1) {
                        appendLog(new String(buffer, 0, size));
                    }
                }
                int code = process.waitFor();
                if (timedOut.get()) return Status.TIMEOUT;
                if (graphics && code == 0) {
                    Bitmap frame = readGraphicsFrame(temp.resolve("frame.ppm"));
                    try {
                        saveFrame(test, frame);
                    } catch (IOException error) {
                        appendLog("[app] Falha ao salvar quadro: " + error + "\n");
                    }
                    post(() -> displayFrame(test, frame));
                }
                return switch (code) {
                    case 0 -> Status.PASS;
                    case 100 -> Status.FAIL;
                    case 101 -> Status.CRASH;
                    case 102 -> Status.TIMEOUT;
                    case 104 -> Status.UNSUPPORTED;
                    default -> code >= 128 ? Status.CRASH : Status.ERRO;
                };
            } finally {
                guard.cancel(true);
            }
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            synchronized (processLock) { runningProcess = null; }
            try (Stream<Path> paths = Files.walk(temp)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            } catch (IOException error) {
                appendLog("[app] Falha ao limpar pasta temporária: " + error + "\n");
            }
        }
    }

    private static Bitmap readGraphicsFrame(Path path) throws IOException {
        // The RSX fixture's fixed 1280×720 render target. The backend emits P6.
        byte[] header = "P6\n1280 720\n255\n".getBytes(StandardCharsets.US_ASCII);
        int[] pixels = new int[1280 * 720];
        if (Files.size(path) != header.length + pixels.length * 3L)
            throw new IOException("Tamanho inesperado do readback Vulkan");
        byte[] ppm = Files.readAllBytes(path);
        if (!Arrays.equals(header, Arrays.copyOf(ppm, header.length)))
            throw new IOException("Formato inesperado do readback Vulkan");
        for (int i = 0, j = header.length; i < pixels.length; i++, j += 3)
            pixels[i] = 0xff000000 | (ppm[j] & 255) << 16
                | (ppm[j + 1] & 255) << 8 | (ppm[j + 2] & 255);
        return Bitmap.createBitmap(pixels, 1280, 720, Bitmap.Config.ARGB_8888);
    }

    private static String[] graphicsTests() {
        return Arrays.stream(GRAPHICS).map(mode -> GRAPHICS_PREFIX + mode).toArray(String[]::new);
    }

    private void restoreResult(String test) {
        String result = history.getString(test, null);
        if (result != null) setResult(test, result, history.getInt(test + ".color", MUTED));
    }

    private Path framePath(String test) {
        return frames.resolve(test.substring(GRAPHICS_PREFIX.length()) + ".png");
    }

    private void saveFrame(String test, Bitmap frame) throws IOException {
        Files.createDirectories(frames);
        Path staging = Files.createTempFile(frames, "frame-", ".png");
        try {
            try (OutputStream out = Files.newOutputStream(staging)) {
                if (!frame.compress(Bitmap.CompressFormat.PNG, 100, out))
                    throw new IOException("Falha na compressão PNG");
            }
            Files.move(staging, framePath(test), StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    private void showSavedFrame(String test) {
        worker.execute(() -> {
            Bitmap frame = BitmapFactory.decodeFile(framePath(test).toString());
            post(() -> {
                if (frame == null) {
                    toast("Ainda não há quadro salvo deste teste");
                    return;
                }
                ImageView image = new ImageView(this);
                image.setAdjustViewBounds(true);
                image.setImageBitmap(frame);
                new android.app.AlertDialog.Builder(this).setTitle(test)
                    .setView(image).setPositiveButton("Fechar", null).show();
            });
        });
    }

    private void displayFrame(String test, Bitmap frame) {
        graphicsFrame.setContentDescription("Quadro renderizado · " + test);
        graphicsFrame.setImageBitmap(frame);
        graphicsFrame.setVisibility(android.view.View.VISIBLE);
    }

    private void appendLog(String text) throws IOException {
        Files.write(log, text.getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        showLog(text);
    }

    private void showLog(String text) {
        post(() -> {
            preview.append(text);
            if (preview.length() > DISPLAY_LIMIT) {
                preview.delete(0, preview.length() - DISPLAY_LIMIT);
                output.setText("Trecho final · copie, exporte ou compartilhe o log\n\n" + preview);
            } else {
                output.setText(preview);
            }
        });
    }

    private void post(Runnable callback) {
        runOnUiThread(() -> { if (!closed) callback.run(); });
    }

    private void setResult(String test, String text, int color) {
        int index = test.startsWith(GRAPHICS_PREFIX)
            ? TESTS.length + Arrays.asList(GRAPHICS).indexOf(test.substring(GRAPHICS_PREFIX.length()))
            : Arrays.asList(TESTS).indexOf(test);
        results[index].setText(text);
        results[index].setTextColor(color);
    }

    private void copyLog() {
        worker.execute(() -> {
            try (InputStream in = Files.newInputStream(log)) {
                byte[] bytes = in.readNBytes(120001);
                boolean clipped = bytes.length > 120000;
                String text = new String(bytes, 0, Math.min(bytes.length, 120000), StandardCharsets.UTF_8);
                post(() -> {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Log Ascension", text));
                    if (clipped) toast("Trecho copiado. Exporte para obter o log completo.");
                });
            } catch (IOException error) {
                post(() -> toast("Falha ao copiar: " + error.getMessage()));
            }
        });
    }

    private void shareLog() {
        worker.execute(() -> {
            try {
                Path directory = Files.createDirectories(getCacheDir().toPath().resolve("shared-logs"));
                String name = java.util.UUID.randomUUID() + ".txt";
                Files.copy(log, directory.resolve(name));
                Uri uri = Uri.parse("content://" + getPackageName() + ".logs/" + name);
                post(() -> {
                    Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    intent.setClipData(ClipData.newUri(getContentResolver(), "Log Ascension", uri));
                    startActivity(Intent.createChooser(intent, "Compartilhar log"));
                });
            } catch (IOException error) {
                post(() -> toast("Falha ao compartilhar: " + error.getMessage()));
            }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if ((request != EXPORT_LOG && request != EXPORT_DIAGNOSTICS) ||
            result != RESULT_OK || data == null || data.getData() == null) return;
        Uri destination = data.getData();
        worker.execute(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(destination, "wt")) {
                if (out == null) throw new IOException("Destino indisponível");
                if (request == EXPORT_DIAGNOSTICS) {
                    try (ZipOutputStream zip = new ZipOutputStream(out)) {
                        zipFile(zip, log, "ascension-runtime-test.txt");
                        Path trace = getFileStreamPath("presentation-exit-trace.pb").toPath();
                        if (Files.isRegularFile(trace)) zipFile(zip, trace, "presentation-exit-trace.pb");
                        for (String mode : GRAPHICS) {
                            Path frame = framePath(GRAPHICS_PREFIX + mode);
                            if (Files.isRegularFile(frame)) zipFile(zip, frame, "frames/" + mode + ".png");
                        }
                    }
                } else {
                    Files.copy(log, out);
                }
                post(() -> toast("Diagnóstico exportado"));
            } catch (IOException error) {
                post(() -> toast("Falha ao exportar: " + error.getMessage()));
            }
        });
    }

    private static void zipFile(ZipOutputStream zip, Path path, String entry) throws IOException {
        zip.putNextEntry(new ZipEntry(entry));
        Files.copy(path, zip);
        zip.closeEntry();
    }

    @Override protected void onResume() {
        super.onResume();
        if (buttons.get(0).isEnabled()) enableLogActions(Files.isRegularFile(log));
        worker.execute(this::recoverPresentationExit);
    }

    private void recoverPresentationExit() {
        try {
            long last = history.getLong("presentation-exit-reported", 0);
            List<ApplicationExitInfo> exits = getSystemService(ActivityManager.class)
                .getHistoricalProcessExitReasons(getPackageName(), 0, 16);
            long newest = last;
            boolean traceSaved = false;
            for (ApplicationExitInfo exit : exits) {
                if (!(getPackageName() + ":presentation").equals(exit.getProcessName()) ||
                    exit.getTimestamp() <= last) continue;
                appendLog("\n" + Instant.ofEpochMilli(exit.getTimestamp()) +
                    " [Vulkan WSI] Saída recuperada do Android · pid=" + exit.getPid() +
                    " reason=" + exit.getReason() + " status=" + exit.getStatus() +
                    " descrição=" + exit.getDescription() + "\n");
                newest = Math.max(newest, exit.getTimestamp());
                if (!traceSaved && exit.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    try (InputStream stream = exit.getTraceInputStream()) {
                        if (stream != null) {
                            int limit = 1024 * 1024;
                            byte[] data = stream.readNBytes(limit + 1);
                            if (data.length <= limit) {
                                Files.write(getFileStreamPath("presentation-exit-trace.pb").toPath(), data);
                                traceSaved = true;
                                appendLog("[Vulkan WSI] Tombstone no ZIP · pid=" + exit.getPid() + "\n");
                            } else {
                                appendLog("[Vulkan WSI] Tombstone excede 1 MiB. Metadados preservados.\n");
                            }
                        }
                    } catch (IOException error) {
                        appendLog("[Vulkan WSI] Falha ao recuperar tombstone: " + error + "\n");
                    }
                }
            }
            if (newest > last) history.edit().putLong("presentation-exit-reported", newest).apply();
            post(() -> {
                if (buttons.get(0).isEnabled()) enableLogActions(Files.isRegularFile(log));
            });
        } catch (IOException | RuntimeException error) {
            android.util.Log.e("AscensionWSI", "Falha ao recuperar saída da apresentação", error);
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    @Override protected void onDestroy() {
        synchronized (processLock) {
            closed = true;
            if (runningProcess != null) runningProcess.destroyForcibly();
        }
        worker.shutdownNow();
        watchdog.shutdownNow();
        super.onDestroy();
    }
}
