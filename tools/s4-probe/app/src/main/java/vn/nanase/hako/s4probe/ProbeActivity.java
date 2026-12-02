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
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Throwaway screen probe for the Xteink S4 (spike, not product code).
 * Pages: gray steps, reading text, UI text, lines/icons, panel refresh, full screen.
 * Volume Down / Up turn pages. Results the owner reads by eye; machine facts go to logcat tag S4PROBE.
 */
public class ProbeActivity extends Activity {
    static final String TAG = "S4PROBE";
    static final int PAGES = 6;
    static final String SAMPLE = "Nguyễn quyển tưởng khuỷu — ă â ê ô ơ ư đ. “Không…?” Demian sẽ không chết.";

    int page;
    boolean immersive;
    boolean ghost;
    String refreshResult = "Chưa thử";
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
        nav.addView(button("Làm mới màn", v -> fullRefresh()), new LinearLayout.LayoutParams(0, px(48), 1));
        nav.addView(button("Sau ▶", v -> turn(1)), new LinearLayout.LayoutParams(0, px(48), 1));
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        logDisplay();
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
        t.setPadding(px(8), px(4), px(8), px(4));
        return t;
    }

    void turn(int d) { page = (page + d + PAGES) % PAGES; show(); }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN) { turn(1); return true; }
        if (code == KeyEvent.KEYCODE_VOLUME_UP) { turn(-1); return true; }
        return super.onKeyDown(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        return code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP || super.onKeyUp(code, e);
    }

    /** Status line drawn by the app; updated only when the page changes, never by a timer. */
    void updateStatus() {
        Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = bat == null ? -1 : bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = bat == null ? 100 : bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        boolean charging = bat != null && bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        String time = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date());
        String pct = level < 0 ? "?" : (level * 100 / Math.max(1, scale)) + "%";
        status.setText(time + "   Pin " + pct + (charging ? " (đang sạc)" : "") + "   Trang " + (page + 1) + "/" + PAGES);
    }

    void show() {
        updateStatus();
        content.removeAllViews();
        View v;
        switch (page) {
            case 0: v = new GrayPage(this); break;
            case 1: v = new TextPage(this, serif, new int[]{16, 18, 22}, "Chữ đọc (Tinos)"); break;
            case 2: v = new TextPage(this, sans, new int[]{12, 14, 16}, "Chữ giao diện (Liberation Sans)"); break;
            case 3: v = new LinePage(this); break;
            case 4: v = refreshPage(); break;
            default: v = fullscreenPage(); break;
        }
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        Log.i(TAG, "page " + (page + 1));
    }

    // ---- Page 1: gray levels ----
    class GrayPage extends View {
        final Paint fill = new Paint(), text = new Paint(Paint.ANTI_ALIAS_FLAG);
        GrayPage(Context c) { super(c); text.setTypeface(sans); text.setTextSize(12 * sp); }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Color.WHITE);
            text.setColor(Color.BLACK);
            float top = 16 * sp, x0 = px(8);
            c.drawText("1. Mức xám: đếm số dải còn khác dải kề bên", x0, top, text);
            c.drawText("Trái 16 mức · Phải 32 mức · Số = thứ tự dải", x0, top + 16 * sp, text);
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
                text.setColor(Color.BLACK);
                c.drawText(String.valueOf(i + 1), left, y + band * 0.8f, text);
            }
        }
    }

    // ---- Pages 2-3: text rendering variants ----
    class TextPage extends View {
        final Typeface face; final int[] sizes; final String title;
        TextPage(Context c, Typeface face, int[] sizes, String title) { super(c); this.face = face; this.sizes = sizes; this.title = title; }
        Paint variant(char v, int size) {
            Paint p = new Paint();
            p.setTypeface(face);
            p.setColor(Color.BLACK);
            p.setTextSize(size * sp);
            switch (v) {
                case 'A': p.setFlags(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG); break; // what Hako reader uses today
                case 'B': p.setFlags(0); break; // no anti-aliasing: pure black pixels
                case 'C': p.setFlags(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG); p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(0.5f * dp); break; // slightly heavier
                default: p.setFlags(0); p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(0.5f * dp); break; // heavier, no AA
            }
            return p;
        }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Color.WHITE);
            Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
            head.setTypeface(sans); head.setTextSize(12 * sp); head.setColor(Color.BLACK);
            float x = px(8), y = 16 * sp;
            c.drawText((page + 1) + ". " + title + ": chọn kiểu nét nhất mỗi cỡ", x, y, head);
            c.drawText("A hiện tại · B không khử răng cưa · C đậm nhẹ · D đậm, không khử", x, y + 16 * sp, head);
            y += 22 * sp;
            for (int size : sizes) {
                for (char v : new char[]{'A', 'B', 'C', 'D'}) {
                    Paint p = variant(v, size);
                    y += size * sp * 1.35f;
                    if (y > getHeight()) return;
                    c.drawText(v + "" + size, x, y, head);
                    float tx = x + 34 * sp;
                    int n = p.breakText(SAMPLE, true, getWidth() - tx - px(4), null);
                    c.drawText(SAMPLE, 0, n, tx, y, p);
                }
                y += 6 * sp;
            }
        }
    }

    // ---- Page 4: lines and icon strokes ----
    class LinePage extends View {
        LinePage(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Color.WHITE);
            Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
            head.setTypeface(sans); head.setTextSize(12 * sp); head.setColor(Color.BLACK);
            float x = px(8), y = 16 * sp;
            c.drawText("4. Nét kẻ và biểu tượng: dòng nào nét, đều, không răng cưa", x, y, head);
            float[] widths = {1, 1.5f, 2, 3};
            y += 14 * sp;
            for (boolean aa : new boolean[]{true, false}) {
                for (float w : widths) {
                    Paint p = new Paint(aa ? Paint.ANTI_ALIAS_FLAG : 0);
                    p.setColor(Color.BLACK); p.setStrokeWidth(w); p.setStyle(Paint.Style.STROKE);
                    y += 30 * sp;
                    c.drawText((aa ? "AA " : "-- ") + w + "px", x, y, head);
                    float lx = x + 70 * sp;
                    c.drawLine(lx, y - 4 * sp, lx + 90 * sp, y - 4 * sp, p);           // horizontal
                    c.drawLine(lx + 100 * sp, y, lx + 150 * sp, y - 18 * sp, p);        // shallow diagonal
                    c.drawCircle(lx + 175 * sp, y - 8 * sp, 10 * sp, p);                 // circle (icon stroke)
                    c.drawRoundRect(lx + 195 * sp, y - 18 * sp, lx + 235 * sp, y, 5 * sp, 5 * sp, p);
                }
                y += 8 * sp;
            }
        }
    }

    // ---- Page 5: panel refresh via the vendor API ----
    View refreshPage() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label("5. Làm mới màn trong app", 15));
        box.addView(label(epdInfo(), 13));
        box.addView(label("Bấm \"Tạo bóng mờ\" vài lần cho màn để lại vệt, rồi bấm \"Làm mới màn\" ở dưới. Vệt có biến hết sau một lần nháy không?", 13));
        View pattern = new View(this) {
            @Override protected void onDraw(Canvas c) {
                c.drawColor(Color.WHITE);
                if (!ghost) return;
                Paint p = new Paint(); p.setColor(Color.BLACK);
                int s = px(12);
                for (int yy = 0; yy < getHeight(); yy += s) for (int xx = (yy / s % 2) * s; xx < getWidth(); xx += 2 * s) c.drawRect(xx, yy, xx + s, yy + s, p);
            }
        };
        box.addView(button("Tạo bóng mờ (bật/tắt ô cờ đen)", v -> { ghost = !ghost; pattern.invalidate(); }), new LinearLayout.LayoutParams(-1, px(48)));
        TextView result = label("Kết quả: " + refreshResult, 13);
        result.setTag("refreshResult");
        box.addView(result);
        box.addView(pattern, new LinearLayout.LayoutParams(-1, 0, 1));
        return box;
    }

    String epdInfo() {
        StringBuilder s = new StringBuilder();
        try {
            Class<?> c = Class.forName("android.epd.ENoteSetting");
            Object o = c.getMethod("getInstance", Context.class).invoke(null, this);
            for (String m : new String[]{"getGlobalEpdMode", "getEinkTextPlus", "getSystemContrast", "getSystemFrameRate"}) {
                try { s.append(m).append(" = ").append(c.getMethod(m).invoke(o)).append('\n'); }
                catch (Throwable e) { s.append(m).append(" lỗi: ").append(e.getClass().getSimpleName()).append('\n'); }
            }
        } catch (Throwable e) {
            s.append("Không có ENoteSetting: ").append(e);
        }
        Log.i(TAG, "epd " + s.toString().replace('\n', ';'));
        return s.toString().trim();
    }

    void fullRefresh() {
        long t0 = SystemClock.elapsedRealtime();
        try {
            Class<?> c = Class.forName("android.epd.ENoteSetting");
            Object o = c.getMethod("getInstance", Context.class).invoke(null, this);
            Method m = c.getMethod("setEpdFullModeOnce", View.class);
            m.invoke(o, root);
            root.invalidate();
            refreshResult = "Đã gọi setEpdFullModeOnce (" + (SystemClock.elapsedRealtime() - t0) + " ms)";
        } catch (Throwable e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            refreshResult = "Lỗi: " + cause;
        }
        Log.i(TAG, "refresh " + refreshResult);
        View r = root.findViewWithTag("refreshResult");
        if (r instanceof TextView) ((TextView) r).setText("Kết quả: " + refreshResult);
    }

    // ---- Page 6: full screen ----
    View fullscreenPage() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label("6. Toàn màn hình", 15));
        TextView info = label("", 13);
        box.addView(button(immersive ? "Hiện lại thanh hệ thống" : "Ẩn thanh hệ thống (toàn màn)", v -> {
            immersive = !immersive; applyImmersive(); show();
        }), new LinearLayout.LayoutParams(-1, px(48)));
        box.addView(info);
        box.addView(label("Dòng giờ · pin ở trên cùng do app tự vẽ, chỉ đổi khi lật trang (không tự vẽ lại mỗi phút). "
                + "Kiểm: thanh hệ thống có ẩn hẳn không, vuốt từ mép trên có gọi lại được không, đổi trang có còn nháy chỗ thanh cũ không.", 13));
        box.post(() -> {
            String s = "Cửa sổ app: " + root.getWidth() + "×" + root.getHeight() + " px (màn 480×800)";
            WindowInsets in = root.getRootWindowInsets();
            if (in != null) s += "\nChừa trên " + in.getSystemWindowInsetTop() + " px, dưới " + in.getSystemWindowInsetBottom() + " px";
            info.setText(s);
            Log.i(TAG, "window " + s.replace('\n', ';') + " immersive=" + immersive);
        });
        return box;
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
    }

    void logDisplay() {
        Log.i(TAG, "display density=" + dp + " scaled=" + sp + " dpi=" + getResources().getDisplayMetrics().densityDpi
                + " model=" + Build.MODEL + " sdk=" + Build.VERSION.SDK_INT);
    }

}
