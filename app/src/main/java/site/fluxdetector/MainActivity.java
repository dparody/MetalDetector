package site.fluxdetector;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class MainActivity extends Activity implements SensorEventListener {
    static final int TEXT = 0xffedf1e8;
    static final int SECONDARY = 0xffa8b5a5;
    static final int LIME = 0xffcefb79;
    static final int AMBER = 0xffffc172;
    private static final int BACKGROUND = 0xff101410;
    private static final int PANEL = 0xff171d17;
    private static final int BORDER = 0xff2d382d;
    private static final int INK = 0xff192513;

    private enum Source { NONE, SENSOR, DEMO }

    private final Detector detector = new Detector();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DecimalFormat format = new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.getDefault()));
    private Source source = Source.NONE;
    private SensorManager sensors;
    private Sensor magneticField;
    private SoundPool soundPool;
    private int toneSample;
    private int toneStream;
    private boolean toneLoaded;
    private boolean soundEnabled = true;
    private boolean fullscreen = true;
    private long startedAt;
    private int threshold = 8;

    private FieldChart chart;
    private TextView current, baseline, peak, badge, detection, thresholdValue, message;
    private Button startButton, calibrateButton, demoButton, fullButton;
    private LinearLayout column;
    private FrameLayout inner;
    private ScrollView scroll;

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (source == Source.NONE) return;
            long now = SystemClock.elapsedRealtime();
            if (source == Source.DEMO) record(now, demoField((now - startedAt) / 1000.0));
            if (source == Source.SENSOR && now - Math.max(startedAt, detector.lastSample) > 7_000) {
                fail("The magnetometer stopped sending readings. Try scanning again.");
                return;
            }

            detector.prune(now);
            chart.render(now, detector.points.isEmpty() ? "Connecting to sensor" : null);
            handler.postDelayed(this, 50);
        }
    };

    @Override
    public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        if (savedState != null) fullscreen = savedState.getBoolean("fullscreen", true);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        magneticField = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        createScreen();
        createAudio();
        applyFullscreen();
        if (magneticField == null) showMessage("This phone has no available magnetometer. You can still try demo data.");
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("fullscreen", fullscreen);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        resizeContent(configuration);
        applyFullscreen();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && fullscreen) applyFullscreen();
    }

    @Override
    protected void onPause() {
        if (source != Source.NONE) stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (soundPool != null) soundPool.release();
        super.onDestroy();
    }

    private void createScreen() {
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setClipToPadding(false);
        inner = new FrameLayout(this);
        column = vertical();
        column.setPadding(dp(16), dp(10), dp(16), dp(16));
        inner.addView(column, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        scroll.addView(inner, new ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);

        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        LinearLayout top = row();
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_flux);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        top.addView(logo, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView brand = label("FLUX", 16, TEXT);
        brand.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        brand.setLetterSpacing(.19f);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(0, -2, 1);
        brandParams.setMarginStart(dp(9));
        top.addView(brand, brandParams);
        fullButton = button("Show bars", false);
        fullButton.setOnClickListener(view -> {
            fullscreen = !fullscreen;
            applyFullscreen();
        });
        fullButton.setMinHeight(dp(44));
        top.addView(fullButton, new LinearLayout.LayoutParams(-2, -2));
        add(column, top, 0);

        TextView title = label("", 36, TEXT);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setLetterSpacing(-.065f);
        SpannableString heading = new SpannableString("Metal detector.");
        heading.setSpan(new ForegroundColorSpan(LIME), heading.length() - 1, heading.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(heading);
        add(column, title, 11);

        LinearLayout introduction = row();
        TextView subtitle = label("See and hear magnetic field changes.", 14, SECONDARY);
        introduction.addView(subtitle, new LinearLayout.LayoutParams(0, -2, 1));
        badge = label("", 12, SECONDARY);
        badge.setPadding(dp(8), dp(5), dp(8), dp(5));
        badge.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        introduction.addView(badge, new LinearLayout.LayoutParams(-2, -2));
        add(column, introduction, 4);

        LinearLayout metrics = row();
        current = metric(metrics, "Current field", LIME, 0);
        baseline = metric(metrics, "Baseline", TEXT, 7);
        peak = metric(metrics, "Peak change", AMBER, 7);
        add(column, metrics, 12);

        LinearLayout graphPanel = card();
        LinearLayout graphHeader = row();
        TextView graphTitle = label("Magnetic field", 17, TEXT);
        graphTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        graphHeader.addView(graphTitle, new LinearLayout.LayoutParams(0, -2, 1));
        graphHeader.addView(label("◆  Possible metal", 12, AMBER));
        add(graphPanel, graphHeader, 0);
        add(graphPanel, label("Rolling 20-second window", 13, SECONDARY), 1);
        chart = new FieldChart(this, detector);
        LinearLayout.LayoutParams chartParams = new LinearLayout.LayoutParams(-1, dp(235));
        chartParams.topMargin = dp(8);
        graphPanel.addView(chart, chartParams);
        LinearLayout graphFooter = row();
        graphFooter.addView(label("Time (s)", 12, SECONDARY), new LinearLayout.LayoutParams(0, -2, 1));
        detection = label("No spikes detected", 13, SECONDARY);
        detection.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        graphFooter.addView(detection);
        add(graphPanel, graphFooter, 6);
        add(column, graphPanel, 10);

        LinearLayout controls = card();
        startButton = button("Start scanning", true);
        startButton.setOnClickListener(view -> {
            if (source == Source.SENSOR) stop();
            else start(Source.SENSOR);
        });
        add(controls, startButton, 0);

        message = label("", 13, AMBER);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setVisibility(View.GONE);
        add(controls, message, 7);

        Switch sound = new Switch(this);
        sound.setText("Detection sound");
        sound.setTextColor(TEXT);
        sound.setTextSize(14);
        sound.setChecked(soundEnabled);
        sound.setMinHeight(dp(44));
        sound.setThumbTintList(new ColorStateList(new int[][] {
                new int[] {android.R.attr.state_checked}, new int[0]
        }, new int[] {LIME, SECONDARY}));
        sound.setOnCheckedChangeListener((view, checked) -> {
            soundEnabled = checked;
            updateTone();
        });
        add(controls, sound, 3);

        LinearLayout thresholdLabel = row();
        TextView thresholdTitle = label("Spike threshold", 14, TEXT);
        thresholdLabel.addView(thresholdTitle, new LinearLayout.LayoutParams(0, -2, 1));
        thresholdValue = label(threshold + " µT", 13, LIME);
        thresholdLabel.addView(thresholdValue);
        add(controls, thresholdLabel, 1);

        SeekBar slider = new SeekBar(this);
        slider.setContentDescription("Spike threshold, from 3 to 30 microteslas");
        if (Build.VERSION.SDK_INT >= 26) {
            slider.setMin(3);
            slider.setMax(30);
            slider.setProgress(threshold);
        } else {
            slider.setMax(27);
            slider.setProgress(threshold - 3);
        }
        slider.setMinHeight(dp(42));
        slider.setProgressTintList(ColorStateList.valueOf(LIME));
        slider.setThumbTintList(ColorStateList.valueOf(LIME));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                threshold = Build.VERSION.SDK_INT >= 26 ? progress : progress + 3;
                thresholdValue.setText(threshold + " µT");
                detector.endSpike();
                refreshDetection();
                updateTone();
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        add(controls, slider, 0);

        LinearLayout actions = row();
        calibrateButton = button("Calibrate baseline", false);
        calibrateButton.setOnClickListener(view -> {
            detector.reset();
            startedAt = SystemClock.elapsedRealtime();
            refreshReadings();
            updateTone();
            setBadge(source == Source.DEMO ? "Calibrating demo" : "Calibrating", AMBER);
            chart.render(startedAt, "Calibrating baseline");
        });
        actions.addView(calibrateButton, new LinearLayout.LayoutParams(0, -2, 1));
        demoButton = button("Try demo data", false);
        demoButton.setOnClickListener(view -> {
            if (source == Source.DEMO) stop();
            else start(Source.DEMO);
        });
        LinearLayout.LayoutParams demoParams = new LinearLayout.LayoutParams(0, -2, 1);
        demoParams.setMarginStart(dp(8));
        actions.addView(demoButton, demoParams);
        add(controls, actions, 1);
        add(controls, label("Keep the phone still and away from metal during calibration.", 12, SECONDARY), 7);
        add(column, controls, 10);

        resizeContent(getResources().getConfiguration());
        refreshControls();
        setBadge("Standby", SECONDARY);
    }

    private void resizeContent(Configuration configuration) {
        FrameLayout.LayoutParams columnParams = (FrameLayout.LayoutParams) column.getLayoutParams();
        columnParams.width = configuration.screenWidthDp > 740 ? dp(720) : -1;
        column.setLayoutParams(columnParams);
        LinearLayout.LayoutParams chartParams = (LinearLayout.LayoutParams) chart.getLayoutParams();
        chartParams.height = dp(Math.max(156, Math.min(320, Math.round(configuration.screenHeightDp * .30f))));
        chart.setLayoutParams(chartParams);
    }

    private void applyFullscreen() {
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if (fullscreen) controller.hide(WindowInsets.Type.systemBars());
                else controller.show(WindowInsets.Type.systemBars());
            }
        } else {
            decor.setSystemUiVisibility(fullscreen ? View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
        }
        fullButton.setText(fullscreen ? "Show bars" : "Full screen");
        scroll.requestApplyInsets();
    }

    private void start(Source next) {
        if (source != Source.NONE) stop();
        detector.reset();
        refreshReadings();
        setMessageVisible(false);
        if (next == Source.SENSOR && magneticField == null) {
            fail("This phone has no available magnetometer. You can still try demo data.");
            return;
        }
        source = next;
        startedAt = SystemClock.elapsedRealtime();
        if (next == Source.SENSOR) {
            if (!sensors.registerListener(this, magneticField, 50_000)) {
                fail("Android could not start the magnetometer. Try scanning again.");
                return;
            }
            setBadge("Connecting", AMBER);
            chart.render(startedAt, "Connecting to sensor");
        } else {
            setBadge("Calibrating demo", AMBER);
            chart.render(startedAt, "Preparing demo");
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refreshControls();
        handler.post(frame);
    }

    private void stop() {
        Source previous = source;
        source = Source.NONE;
        if (previous == Source.SENSOR) sensors.unregisterListener(this);
        handler.removeCallbacks(frame);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        detector.endSpike();
        updateTone();
        refreshControls();
        refreshDetection();
        long now = SystemClock.elapsedRealtime();
        detector.prune(now);
        chart.render(now, detector.points.isEmpty() ? "Waiting for a signal" : null);
        setBadge(previous == Source.DEMO ? "Demo paused" : "Paused", previous == Source.DEMO ? AMBER : SECONDARY);
    }

    private void fail(String detail) {
        stop();
        setBadge("Sensor unavailable", AMBER);
        if (detector.points.isEmpty()) chart.render(SystemClock.elapsedRealtime(), "Sensor unavailable");
        showMessage(detail);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (source != Source.SENSOR || event.sensor.getType() != Sensor.TYPE_MAGNETIC_FIELD) return;
        float[] axis = event.values;
        double x = axis[0], y = axis[1], z = axis[2];
        record(SystemClock.elapsedRealtime(), (float) Math.sqrt(x * x + y * y + z * z));
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private void record(long now, float strength) {
        if (!detector.record(now, strength, threshold)) return;
        if (Float.isNaN(detector.baseline)) {
            setBadge(source == Source.DEMO ? "Calibrating demo" : "Calibrating", AMBER);
        } else {
            setBadge(source == Source.DEMO ? "Demo data" : "Live", source == Source.DEMO ? AMBER : LIME);
        }
        refreshReadings();
        updateTone();
    }

    private void createAudio() {
        AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        soundPool = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attributes).build();
        soundPool.setOnLoadCompleteListener((pool, sample, status) -> {
            if (sample == toneSample) toneLoaded = status == 0;
        });
        toneSample = soundPool.load(this, R.raw.flux_tone, 1);
    }

    private void updateTone() {
        boolean shouldPlay = source != Source.NONE && soundEnabled && detector.spikeActive() && toneLoaded;
        if (!shouldPlay) {
            if (toneStream != 0) soundPool.stop(toneStream);
            toneStream = 0;
            return;
        }
        float rate = Detector.pitchHz(detector.change) / 440f;
        if (toneStream == 0) toneStream = soundPool.play(toneSample, .28f, .28f, 1, -1, rate);
        else soundPool.setRate(toneStream, rate);
    }

    private void refreshReadings() {
        setText(current, number(detector.field));
        setText(baseline, number(detector.baseline));
        setText(peak, number(detector.peak));
        refreshDetection();
        calibrateButton.setEnabled(source != Source.NONE && !Float.isNaN(detector.baseline));
    }

    private void refreshDetection() {
        boolean active = detector.spikeActive();
        setText(detection, active ? "Possible metal detected" : detector.detected ? "Spike recorded" : "No spikes detected");
        detection.setTextColor(active ? AMBER : SECONDARY);
    }

    private void refreshControls() {
        startButton.setText(source == Source.SENSOR ? "Stop scanning" : "Start scanning");
        demoButton.setText(source == Source.DEMO ? "Stop demo" : "Try demo data");
        calibrateButton.setEnabled(source != Source.NONE && !Float.isNaN(detector.baseline));
    }

    private void setBadge(String text, int color) {
        if (text.contentEquals(badge.getText())) return;
        badge.setText(text);
        badge.setTextColor(color);
        badge.setBackground(shape(color == LIME ? 0xff252f1c : color == AMBER ? 0xff2a2218 : PANEL,
                color == LIME ? 0xff536540 : color == AMBER ? 0xff664d30 : BORDER, 20));
    }

    private void showMessage(String text) {
        message.setText(text);
        setMessageVisible(true);
    }

    private void setMessageVisible(boolean visible) {
        message.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private TextView metric(LinearLayout parent, String title, int color, int gap) {
        LinearLayout panel = vertical();
        panel.setPadding(dp(9), dp(8), dp(9), dp(9));
        panel.setBackground(shape(color == LIME ? 0xff222c1d : PANEL, color == LIME ? 0xff414e35 : BORDER, 9));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.setMarginStart(dp(gap));
        parent.addView(panel, params);
        add(panel, label(title, 12, SECONDARY), 0);
        TextView number = label("—", 21, color);
        number.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        add(panel, number, 3);
        add(panel, label("µT", 11, SECONDARY), 1);
        return number;
    }

    private LinearLayout card() {
        LinearLayout panel = vertical();
        panel.setPadding(dp(12), dp(10), dp(12), dp(10));
        panel.setBackground(shape(PANEL, BORDER, 12));
        return panel;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView label(String value, float size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        return text;
    }

    private Button button(String title, boolean primary) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextSize(14);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(new ColorStateList(new int[][] {
            new int[] {-android.R.attr.state_enabled}, new int[0]
        }, new int[] {0xff859182, primary ? INK : TEXT}));
        button.setMinHeight(dp(45));
        button.setMinimumHeight(dp(45));
        button.setMinimumWidth(0);
        button.setPadding(dp(8), dp(7), dp(8), dp(7));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x389ebc87),
                shape(primary ? LIME : PANEL, primary ? LIME : 0xff495648, 8), null));
        button.setStateListAnimator(null);
        return button;
    }

    private GradientDrawable shape(int fill, int outline, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), outline);
        return shape;
    }

    private void add(LinearLayout layout, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        layout.addView(child, params);
    }

    private void setText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    private String number(float value) {
        return Float.isNaN(value) ? "—" : format.format(value);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static float demoField(double time) {
        double phase = time % 15;
        double first = phase - 4.5;
        double second = phase - 10.5;
        return (float) (46 + 1.2 * Math.sin(time * 2.1) + .45 * Math.sin(time * 13)
                + 23 * Math.exp(-first * first / .32) + 34 * Math.exp(-second * second / .8));
    }
}
