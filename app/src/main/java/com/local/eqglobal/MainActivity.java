package com.local.eqglobal;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_PERM = 21;
    private static final int REQ_PROJ = 22;

    private static final String[] PRESET_NAMES = {"平直", "人声", "低音", "摇滚", "流行"};
    private static final float[][] PRESET_GAINS = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            {-3, -2, -1, 1, 2, 3, 3, 1, 0, -1},
            {6, 5, 3, 1, 0, -1, -1, 0, 0, 0},
            {4, 3, 1, -1, -1, 0, 2, 3, 3, 2},
            {2, 1, 0, 1, 2, 2, 1, 1, 2, 1}
    };

    private final SeekBar[] sliders = new SeekBar[Eq.BANDS];
    private final TextView[] values = new TextView[Eq.BANDS];
    private TextView status;
    private TextView levelView;
    private Switch muteSwitch;
    private Button actionBtn;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            boolean on = CaptureService.running;
            actionBtn.setText(on ? "停止全局音效" : "开启全局音效");
            if (CaptureService.lastError != null) {
                status.setText(CaptureService.lastError);
            } else if (on) {
                status.setText("运行中：所有音乐、视频、抖音的声音都会经过 EQ");
            } else {
                status.setText("未开启。点下方按钮，系统会弹两个授权窗，都点允许");
            }
            int pct = (int) (CaptureService.lastPeak * 100L / 32767L);
            levelView.setText("输入电平：" + Math.max(0, Math.min(100, pct)) + "%");
            ui.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(build());
        for (int i = 0; i < Eq.BANDS; i++) {
            sliders[i].setProgress((int) (Eq.getGain(i) * 10) + 120);
        }
        ui.post(poll);
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private TextView label(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        t.setPadding(dp(2), dp(6), dp(2), dp(6));
        return t;
    }

    private Button button(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setMinHeight(dp(52));
        return b;
    }

    private ViewGroup build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(0xFF0E1020);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpLeft = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 0.40f);
        lpLeft.setMargins(0, 0, dp(14), 0);

        left.addView(label("全局音效 · 10 段 EQ", 22, true, 0xFFE8ECFF));
        left.addView(label("原理：抓取其它 App 正在播的声音 → 过 10 段 EQ → 重新输出。\n"
                + "所以抖音、B 站、本地音乐都吃效果。", 13, false, 0xFF9AA4C0));

        status = label("未开启", 13, false, 0xFF22D3EE);
        left.addView(status);

        levelView = label("输入电平：0%", 12, false, 0xFF7F8AA8);
        left.addView(levelView);

        muteSwitch = new Switch(this);
        muteSwitch.setText("静音原声(推荐)");
        muteSwitch.setTextSize(13);
        muteSwitch.setTextColor(0xFFCDD6F4);
        muteSwitch.setChecked(CaptureService.muteSource);
        muteSwitch.setOnCheckedChangeListener((b, checked) -> {
            CaptureService.muteSource = checked;
            if (CaptureService.running) {
                status.setText("开关已改，先停止再开启才生效");
            }
        });
        left.addView(muteSwitch);

        actionBtn = button("开启全局音效");
        actionBtn.setOnClickListener(v -> toggle());
        left.addView(actionBtn);

        left.addView(label("说明：免 root 只能「抓取-处理-重播」。开着静音原声时，媒体音量会被压到 0，"
                + "处理后的声音走闹钟通道，用音量键调闹钟音量即可。\n"
                + "禁止内录的 App(Spotify、Chrome、奈飞)不吃效果。",
                11, false, 0xFF7F8AA8));

        root.addView(left, lpLeft);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpRight = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 0.60f);

        right.addView(label("一键预设", 14, true, 0xFFE8ECFF));
        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < PRESET_NAMES.length; i++) {
            final int idx = i;
            Button pb = button(PRESET_NAMES[i]);
            pb.setTextSize(13);
            pb.setMinHeight(dp(44));
            pb.setOnClickListener(v -> applyPreset(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(0, 0, dp(6), 0);
            presetRow.addView(pb, lp);
        }
        right.addView(presetRow);

        ScrollView scroll = new ScrollView(this);
        LinearLayout bands = new LinearLayout(this);
        bands.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < Eq.BANDS; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            String hz = Eq.FREQS[i] >= 1000
                    ? String.format("%.1fk", Eq.FREQS[i] / 1000f)
                    : String.format("%.0f", Eq.FREQS[i]);
            TextView hzView = label(hz, 12, false, 0xFFCDD6F4);
            hzView.setWidth(dp(52));
            row.addView(hzView);

            SeekBar sb = new SeekBar(this);
            sb.setMax(240);
            sb.setProgress(120);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    float db = (progress - 120) / 10f;
                    Eq.setGain(idx, db);
                    values[idx].setText(String.format("%+.1f", db));
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                }
            });
            sliders[i] = sb;
            LinearLayout.LayoutParams lpSb = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(sb, lpSb);

            TextView v = label("0.0", 12, false, 0xFF22D3EE);
            v.setWidth(dp(56));
            v.setGravity(Gravity.END);
            values[i] = v;
            row.addView(v);

            bands.addView(row);
        }
        scroll.addView(bands);
        right.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(right, lpRight);
        return root;
    }

    private void applyPreset(int index) {
        if (index < 0 || index >= PRESET_GAINS.length) {
            return;
        }
        for (int i = 0; i < Eq.BANDS; i++) {
            sliders[i].setProgress((int) (PRESET_GAINS[index][i] * 10) + 120);
        }
    }

    private void toggle() {
        if (CaptureService.running) {
            Intent i = new Intent(this, CaptureService.class).setAction(CaptureService.ACTION_STOP);
            startService(i);
            CaptureService.running = false;
            status.setText("已停止");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_PERM);
            return;
        }
        askProjection();
    }

    private void askProjection() {
        MediaProjectionManager mgr = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        if (mgr == null) {
            Toast.makeText(this, "系统不支持内录", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivityForResult(mgr.createScreenCaptureIntent(), REQ_PROJ);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] perms, int[] granted) {
        super.onRequestPermissionsResult(request, perms, granted);
        if (request == REQ_PERM) {
            if (granted.length > 0 && granted[0] == PackageManager.PERMISSION_GRANTED) {
                askProjection();
            } else {
                status.setText("没有录音权限，无法内录，请到系统设置里手动开启");
            }
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_PROJ) {
            return;
        }
        if (result != RESULT_OK || data == null) {
            status.setText("授权被取消，无法内录");
            return;
        }
        Intent svc = new Intent(this, CaptureService.class)
                .setAction(CaptureService.ACTION_START)
                .putExtra(CaptureService.EXTRA_CODE, result)
                .putExtra(CaptureService.EXTRA_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        status.setText("正在启动…");
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(poll);
        super.onDestroy();
    }
}
