package vn.nanase.hako.s4probe;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Throwaway screen probe for the Xteink S4 (spike, not product code). Round 2.
 * Pages: gray steps, light backgrounds, reading text weight, UI text weight, panel refresh methods, full screen + swipe lock.
 * Volume Down / Up turn pages. Machine facts go to logcat tag S4PROBE; the owner judges the rest by eye.
 */
public class ProbeActivity extends Activity {
    static final String TAG = "S4PROBE";
    static final int PAGES = 6;
    static final String SAMPLE = "Nguyễn quyển tưởng khuỷu — ă â ê ô ơ ư đ. “Không…?” Demian sẽ không chết.";

    final Handler main = new Handler(Looper.getMainLooper());
    int page;
    boolean immersive;
    boolean ghost;
    /** 0 = unlocked, 1 = lock A (vendor status bar lock), 2 = lock B (re-hide bars only). */
    int lockMode;
    long lastRehide;
    Boolean panelLockBefore;
    String lastResult = "Chưa thử";
    LinearLayout root;
    TextView status;
    FrameLayout content;
    Typeface serif, sans;
    float dp, sp;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        sp = getResources().getDisplayMetrics().scaledDensity;
        serif = font("Tinos.ttf", Typeface.SERIF);
        sans = font("LiberationSans.ttf", Typeface.SANS_SERIF);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        status = new TextView(this);
        status.setTextColor(Color.BLACK);
        status.setTextSize(13);
        status.setPadding(px(8), px(4), px(8), px(4));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nav = new LinearLayout(this);
        nav.addView(button("◀ Trước", v -> turn(-1)), new LinearLayout.LayoutParams(0, px(48), 1));
        nav.addView(button("Sau ▶", v -> turn(1)), new LinearLayout.LayoutParams(0, px(48), 1));
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        getWindow().getDecorView().setOnApplyWindowInsetsListener((v, in) -> {
            long now = android.os.SystemClock.elapsedRealtime();
            if (lockMode != 0 && Build.VERSION.SDK_INT >= 30 && in.isVisible(WindowInsets.Type.statusBars()) && now - lastRehide > 500) {
                lastRehide = now;
                Log.i(TAG, "lock: system bar appeared while locked, hiding again");
                main.post(this::applyImmersive);
            }
            return v.onApplyWindowInsets(in);
        });
        Log.i(TAG, "round2 display density=" + dp + " dpi=" + getResources().getDisplayMetrics().densityDpi + " sdk=" + Build.VERSION.SDK_INT);
        show();
    }

    Typeface font(String asset, Typeface fallback) {
        try { return Typeface.createFromAsset(getAssets(), asset); } catch (Throwable e) { return fallback; }
    }

    int px(float v) { return Math.round(v * dp); }

    Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setOnClickListener(l);
        return b;
    }

    TextView label(String text, float size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(Color.BLACK);
        t.setPadding(px(8), px(3), px(8), px(3));
        return t;
    }

    void turn(int d) { page = (page + d + PAGES) % PAGES; show(); }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_VOLUME_UP && lockMode != 0) {
            if (e.getRepeatCount() >= 8) unlock("giữ Âm lượng lên");
            return true;
        }
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN) { if (lockMode == 0) turn(1); return true; }
        if (code == KeyEvent.KEYCODE_VOLUME_UP) { turn(-1); return true; }
        return super.onKeyDown(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        return code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP || super.onKeyUp(code, e);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (lockMode != 0) return true; // touch lock: swallow every touch
        return super.dispatchTouchEvent(ev);
    }

    /** Status line drawn by the app; updated only when the page changes, never by a timer. */
    void updateStatus() {
        Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = bat == null ? -1 : bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = bat == null ? 100 : bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        boolean charging = bat != null && bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        String time = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date());
        String pct = level < 0 ? "?" : (level * 100 / Math.max(1, scale)) + "%";
        status.setText(time + "   Pin " + pct + (charging ? " (đang sạc)" : "") + "   Trang " + (page + 1) + "/" + PAGES + "  (vòng 2)");
    }

    void show() {
        updateStatus();
        content.removeAllViews();
        View v;
        switch (page) {
            case 0: v = new GrayPage(this); break;
            case 1: v = new LightBgPage(this); break;
            case 2: v = new TextPage(this, serif, new int[]{20, 22}, "BEFGD", "Chữ đọc (Tinos), không khử răng cưa"); break;
            case 3: v = new TextPage(this, sans, new int[]{14, 15, 16}, "BEF", "Chữ giao diện, không khử răng cưa"); break;
            case 4: v = refreshPage(); break;
            default: v = lockPage(); break;
        }
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        Log.i(TAG, "page " + (page + 1));
    }

    Paint headPaint() {
        Paint head = new Paint();
        head.setTypeface(sans); head.setTextSize(13 * sp); head.setColor(Color.BLACK);
        return head;
    }

    // ---- Page 1: gray levels ----
    class GrayPage extends View {
        final Paint fill = new Paint(), text = headPaint();
        GrayPage(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Color.WHITE);
            float x0 = px(8), top = 16 * sp;
            c.drawText("1. Câu mới: cột phải, dải 28–32 có khác nhau", x0, top, text);
            c.drawText("và có khác nền trắng ngoài khung không?", x0, top + 17 * sp, text);
            float y0 = top + 26 * sp, h = getHeight() - y0 - px(4), mid = getWidth() / 2f;
            drawSteps(c, 16, px(4), mid - px(4), y0, h);
            drawSteps(c, 32, mid + px(4), getWidth() - px(4), y0, h);
        }
        void drawSteps(Canvas c, int n, float left, float right, float y0, float h) {
            float band = h / n, labelW = 22 * sp;
            text.setTextSize(Math.min(12 * sp, band * 0.8f));
            for (int i = 0; i < n; i++) {
                int g = Math.round(255f * i / (n - 1));
                fill.setColor(Color.rgb(g, g, g));
                float y = y0 + i * band;
                c.drawRect(left + labelW, y, right, y + band, fill);
                c.drawText(String.valueOf(i + 1), left, y + band * 0.8f, text);
            }
            Paint frame = new Paint(); frame.setStyle(Paint.Style.STROKE); frame.setColor(Color.BLACK); frame.setStrokeWidth(1);
            c.drawRect(left + labelW, y0, right, y0 + h, frame);
        }
    }

    // ---- Page 2: light backgrounds behind text (for highlights / selected rows) ----
    class LightBgPage extends View {
        LightBgPage(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Color.WHITE);
            Paint head = headPaint();
            float x = px(8), y = 16 * sp;
            c.drawText("2. Nền xám nhạt sau chữ (để đánh dấu dòng đang chọn)", x, y, head);
            c.drawText("Nền nào còn thấy rõ mà chữ vẫn đọc tốt?", x, y + 17 * sp, head);
            y += 26 * sp;
            int[] steps = {20, 22, 24, 26, 27, 28, 29, 30, 31};
            float rowH = (getHeight() - y - px(4)) / steps.length;
            Paint fill = new Paint(), text = new Paint();
            text.setTypeface(sans); text.setTextSize(14 * sp); text.setColor(Color.BLACK);
            for (int i = 0; i < steps.length; i++) {
                int g = Math.round(255f * (steps[i] - 1) / 31);
                fill.setColor(Color.rgb(g, g, g));
                float top = y + i * rowH;
                c.drawRect(0, top + 2, getWidth(), top + rowH - 2, fill);
                c.drawText("Nền " + steps[i] + "/32 · Quyển 1: Khu Rừng Mùa Đông", x, top + rowH * 0.65f, text);
            }
        }
    }

    // ---- Pages 3-4: text weight variants, all without anti-aliasing ----
    class TextPage extends View {
        final Typeface face; final int[] sizes; final String variants, title;
        TextPage(Context c, Typeface face, int[] sizes, String variants, String title) {
            super(c); this.face = face; this.sizes = sizes; this.variants = variants; this.title = title;
        }
        Paint variant(char v, int size) {
            Paint p = new Paint(); // no ANTI_ALIAS_FLAG: pure black pixels (round 1 winner "B")
            p.setTypeface(face);
            p.setColor(Color.BLACK);
            p.setTextSize(size * sp);
            switch (v) {
                case 'E': p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(0.3f); break;
                case 'F': p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(0.5f); break;
                case 'G': p.setFakeBoldText(true); break;
                case 'D': p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(0.5f * dp); break;
                default: break; // B
            }
            return p;
        }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Color.WHITE);
            Paint head = headPaint();
            float x = px(8), y = 16 * sp;
            c.drawText((page + 1) + ". " + title, x, y, head);
            c.drawText("B mảnh · E +0.3px · F +0.5px · G đậm giả · D đậm (vòng 1)", x, y + 17 * sp, head);
            y += 24 * sp;
            for (int size : sizes) {
                for (char v : variants.toCharArray()) {
                    Paint p = variant(v, size);
                    y += size * sp * 1.32f;
                    if (y > getHeight()) return;
                    c.drawText(v + "" + size, x, y, head);
                    float tx = x + 34 * sp;
                    int n = p.breakText(SAMPLE, true, getWidth() - tx - px(4), null);
                    c.drawText(SAMPLE, 0, n, tx, y, p);
                }
                y += 8 * sp;
            }
        }
    }

    // ---- Page 5: panel refresh methods ----
    View refreshPage() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label("5. Xóa bóng mờ: bấm \"Tạo bóng mờ\" 3–4 lần, rồi thử từng cách. Cách nào màn nháy và hết vệt?", 13));
        View pattern = new View(this) {
            @Override protected void onDraw(Canvas c) {
                c.drawColor(Color.WHITE);
                if (!ghost) return;
                Paint p = new Paint(); p.setColor(Color.BLACK);
                int s = px(12);
                for (int yy = 0; yy < getHeight(); yy += s) for (int xx = (yy / s % 2) * s; xx < getWidth(); xx += 2 * s) c.drawRect(xx, yy, xx + s, yy + s, p);
            }
        };
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, px(44));
        box.addView(button("Tạo bóng mờ (bật/tắt ô cờ)", v -> { ghost = !ghost; pattern.invalidate(); }), bp);
        box.addView(button("Cách 1: lệnh hãng cho cả cửa sổ", v -> refresh(1)), bp);
        box.addView(button("Cách 2: lệnh hãng rồi dựng lại trang", v -> refresh(2)), bp);
        box.addView(button("Cách 3: tự nháy đen rồi trắng", v -> refresh(3)), bp);
        box.addView(button("Cách 4: tín hiệu làm mới của hãng", v -> refresh(4)), bp);
        TextView result = label("Kết quả: " + lastResult, 12);
        result.setTag("result");
        box.addView(result);
        box.addView(pattern, new LinearLayout.LayoutParams(-1, 0, 1));
        return box;
    }

    Object vendor() throws Exception {
        Class<?> c = Class.forName("android.epd.ENoteSetting");
        return c.getMethod("getInstance", Context.class).invoke(null, this);
    }

    Object vendorCall(String name, Class<?>[] sig, Object... args) throws Exception {
        Object o = vendor();
        return o.getClass().getMethod(name, sig).invoke(o, args);
    }

    void invalidateAll(View v) {
        v.invalidate();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) invalidateAll(((ViewGroup) v).getChildAt(i));
    }

    void refresh(int method) {
        View decor = getWindow().getDecorView();
        String r;
        try {
            switch (method) {
                case 1:
                    vendorCall("setEpdFullModeOnce", new Class<?>[]{View.class}, decor);
                    invalidateAll(decor);
                    r = "Cách 1: đã gọi lệnh hãng cho cửa sổ";
                    break;
                case 2:
                    vendorCall("setEpdFullModeOnce", new Class<?>[]{View.class}, decor);
                    main.postDelayed(() -> { boolean g = ghost; show(); ghost = g; invalidateAll(getWindow().getDecorView()); }, 30);
                    r = "Cách 2: đã gọi lệnh hãng, dựng lại trang";
                    break;
                case 3: {
                    ViewGroup d = (ViewGroup) decor;
                    View black = new View(this);
                    black.setBackgroundColor(Color.BLACK);
                    d.addView(black, new ViewGroup.LayoutParams(-1, -1));
                    main.postDelayed(() -> {
                        black.setBackgroundColor(Color.WHITE);
                        main.postDelayed(() -> d.removeView(black), 250);
                    }, 250);
                    r = "Cách 3: tự nháy đen 250 ms, trắng 250 ms";
                    break;
                }
                default: {
                    StringBuilder s = new StringBuilder("Cách 4: ");
                    for (String action : new String[]{"com.wetao.screen_full_refresh", "com.flash.force_epd_full"}) {
                        try { sendBroadcast(new Intent(action)); s.append(action).append(" gửi được; "); }
                        catch (Throwable e) { s.append(action).append(" bị chặn (").append(e.getClass().getSimpleName()).append("); "); }
                    }
                    r = s.toString();
                    break;
                }
            }
        } catch (Throwable e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            r = "Cách " + method + " lỗi: " + cause;
        }
        lastResult = r;
        Log.i(TAG, "refresh " + r);
        View t = root.findViewWithTag("result");
        if (t instanceof TextView) ((TextView) t).setText("Kết quả: " + r);
    }

    // ---- Page 6: full screen and swipe lock ----
    View lockPage() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label("6. Khóa cảm ứng không cho vuốt gọi thanh hệ thống", 15));
        box.addView(label("Bấm một kiểu khóa. Trong 60 giây: thử chạm, thử vuốt từ mép trên. "
                + "Mở sớm: giữ Âm lượng lên khoảng 1 giây. Hết 60 giây tự mở.", 13));
        String panel;
        try { panel = String.valueOf(vendorCall("isStatusbarPanelLock", new Class<?>[]{})); } catch (Throwable e) { panel = "không đọc được"; }
        boolean canWrite = android.provider.Settings.System.canWrite(this);
        box.addView(label("Quyền sửa cài đặt hệ thống: " + (canWrite ? "ĐÃ CÓ" : "CHƯA CÓ (Khóa A cần quyền này)") + " · Khóa thanh của hãng hiện tại: " + panel, 12));
        if (!canWrite) box.addView(button("Cấp quyền sửa cài đặt hệ thống", v -> startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + getPackageName())))), new LinearLayout.LayoutParams(-1, px(48)));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, px(48));
        box.addView(button("Khóa A: toàn màn + khóa thanh của hãng", v -> lock(1)), bp);
        box.addView(button("Khóa B: toàn màn + tự đóng bảng thông báo", v -> lock(2)), bp);
        box.addView(button(immersive ? "Hiện lại thanh hệ thống" : "Chỉ ẩn thanh (không khóa)", v -> { immersive = !immersive; applyImmersive(); show(); }), bp);
        TextView result = label("Kết quả: " + lastResult, 12);
        box.addView(result);
        return box;
    }

    final Runnable autoUnlock = () -> unlock("hết 60 giây");

    void lock(int mode) {
        lockMode = mode;
        immersive = true;
        applyImmersive();
        String r = "Khóa " + (mode == 1 ? "A" : "B") + " đang bật";
        if (mode == 1) {
            try {
                panelLockBefore = (Boolean) vendorCall("isStatusbarPanelLock", new Class<?>[]{});
                vendorCall("setStatusbarPanelLock", new Class<?>[]{boolean.class}, true);
                r += "; khóa thanh hãng: trước=" + panelLockBefore + ", sau=" + vendorCall("isStatusbarPanelLock", new Class<?>[]{});
            } catch (Throwable e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                r += "; khóa thanh hãng lỗi: " + cause;
                panelLockBefore = null;
            }
        }
        lastResult = r;
        Log.i(TAG, "lock " + r);
        main.removeCallbacks(autoUnlock);
        main.postDelayed(autoUnlock, 60_000);
        show();
    }

    void unlock(String why) {
        if (lockMode == 0) return;
        String r = "Đã mở khóa (" + why + ")";
        if (lockMode == 1 && panelLockBefore != null) {
            try {
                vendorCall("setStatusbarPanelLock", new Class<?>[]{boolean.class}, panelLockBefore);
                r += "; trả khóa thanh hãng về " + panelLockBefore;
            } catch (Throwable e) { r += "; trả khóa thanh hãng lỗi: " + e; }
        }
        lockMode = 0;
        panelLockBefore = null;
        main.removeCallbacks(autoUnlock);
        lastResult = r;
        Log.i(TAG, "lock " + r);
        show();
    }

    /** Lock B: close the shade the moment it opens. */
    void collapseShade() {
        StringBuilder r = new StringBuilder("collapse:");
        try { sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)); r.append(" close-dialogs ok;"); }
        catch (Throwable e) { r.append(" close-dialogs ").append(e.getClass().getSimpleName()).append(';'); }
        try { Object sb = getSystemService("statusbar"); sb.getClass().getMethod("collapsePanels").invoke(sb); r.append(" collapsePanels ok"); }
        catch (Throwable e) { Throwable c = e.getCause() != null ? e.getCause() : e; r.append(" collapsePanels ").append(c); }
        Log.i(TAG, "lock " + r);
    }

    void applyImmersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(!immersive);
            WindowInsetsController ic = getWindow().getInsetsController();
            if (ic == null) return;
            if (immersive) {
                ic.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            } else {
                ic.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            }
        } else {
            int f = immersive ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0;
            getWindow().getDecorView().setSystemUiVisibility(f);
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && immersive) applyImmersive();
        if (!hasFocus && lockMode != 0) { Log.i(TAG, "lock: window lost focus while locked (shade or another window opened)"); if (lockMode == 2) collapseShade(); }
    }

    /** Never leave the vendor status bar lock on when the probe is not in front. */
    @Override protected void onPause() {
        unlock("app rời màn hình");
        super.onPause();
    }
}
