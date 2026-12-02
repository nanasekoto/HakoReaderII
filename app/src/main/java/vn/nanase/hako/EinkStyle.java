package vn.nanase.hako;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Every rendering rule that exists only for the e-ink S4 (docs/DESIGN.md, measured 2026-12-02).
 * Callers check nothing themselves: each method is a no-op on the phone layout.
 */
public final class EinkStyle {
 private EinkStyle(){}
 /** The only gray the S4 shows usefully behind text: step 26/32. */
 public static final int MARK=0xFFCECECE;
 public static final String STATUS_TAG="device_status",FLASH_TAG="eink_flash";
 public static final int FLASH_PHASE_MS=250;
 /** Icon kinds drawn with diagonal strokes; those read best at 2px on the panel, the rest at 1px. */
 private static final java.util.Set<Integer> DIAGONAL_ICONS=new java.util.HashSet<>(java.util.Arrays.asList(4,5,8,10,12,17,18,21));

 /** Text without anti-aliasing and only black or white ink. Safe to call repeatedly. */
 public static void apply(View view){
  if(view==null||!DeviceProfile.eink(view.getContext()))return;
  applyTree(view);
 }
 private static void applyTree(View view){
  if(view instanceof TextView){
   TextView t=(TextView)view;
   if(t.getPaint().isAntiAlias())t.getPaint().setAntiAlias(false);
   if(t.getPaint().isSubpixelText())t.getPaint().setSubpixelText(false);
   int color=t.getCurrentTextColor();
   if(color!=Color.BLACK&&color!=Color.WHITE)t.setTextColor(isLight(color)?Color.WHITE:Color.BLACK);
  }
  if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int n=0;n<g.getChildCount();n++)applyTree(g.getChildAt(n));}
 }
 /** Light text only exists on dark badges; everything else becomes black. */
 private static boolean isLight(int color){return (Color.red(color)+Color.green(color)+Color.blue(color))/3>=200;}

 /** Keeps {@link #apply} true for views added later (lists, async screens). */
 public static void watch(View root){
  if(root==null||!DeviceProfile.eink(root.getContext()))return;
  apply(root);
  root.getViewTreeObserver().addOnGlobalLayoutListener(()->applyTree(root));
 }

 public static float iconStroke(Context c,int kind,float scale){
  float px=DIAGONAL_ICONS.contains(kind)?2f:1f;
  return px/Math.max(.01f,scale);
 }

 /** Whole screen for the app; the system bars only return on an edge swipe. */
 public static void immersive(Window window){
  if(window==null||!DeviceProfile.eink(window.getContext()))return;
  if(Build.VERSION.SDK_INT>=30){
   window.setDecorFitsSystemWindows(false);
   WindowInsetsController ic=window.getInsetsController();
   if(ic==null)return;
   ic.hide(WindowInsets.Type.statusBars()|WindowInsets.Type.navigationBars());
   ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
  }else{
   window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
  }
 }

 /** "15:23 · 87%", read when a screen is built; never on a timer (each redraw costs power on e-ink). */
 public static String deviceStatus(Context c){
  Intent bat=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
  int level=bat==null?-1:bat.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=bat==null?100:bat.getIntExtra(BatteryManager.EXTRA_SCALE,100);
  String time=new java.text.SimpleDateFormat("HH:mm",java.util.Locale.ROOT).format(new java.util.Date());
  return time+" · "+(level<0?"?":(level*100/Math.max(1,scale)))+"%";
 }

 /** Time, battery and the screen refresh button, placed inside an existing header row. Null on the phone. */
 public static View statusCell(Activity a,Runnable refresh){
  if(!DeviceProfile.eink(a))return null;
  LinearLayout cell=new LinearLayout(a);cell.setGravity(Gravity.CENTER_VERTICAL);
  TextView text=new TextView(a);text.setTag(STATUS_TAG);text.setText(deviceStatus(a));text.setTextSize(14);text.setTextColor(Color.BLACK);text.setSingleLine(true);
  int pad=Math.round(4*a.getResources().getDisplayMetrics().density);text.setPadding(pad,0,pad,0);
  cell.addView(text,new LinearLayout.LayoutParams(-2,-2));
  int size=Math.round(48*a.getResources().getDisplayMetrics().density);
  cell.addView(new IconButton(a,8,"Làm mới màn",refresh!=null?refresh:()->flash(a)),new LinearLayout.LayoutParams(size,size));
  return cell;
 }

 /** Clears ghosting: the vendor full-refresh call does not, a black then white frame does (measured). */
 public static void flash(Activity a){
  if(a==null||!DeviceProfile.eink(a)||a.isFinishing())return;
  ViewGroup decor=(ViewGroup)a.getWindow().getDecorView();
  if(decor.findViewWithTag(FLASH_TAG)!=null)return;
  View cover=new View(a);cover.setTag(FLASH_TAG);cover.setBackgroundColor(Color.BLACK);cover.setClickable(true);cover.setOnTouchListener((v,e)->true);
  decor.addView(cover,new ViewGroup.LayoutParams(-1,-1));
  Handler h=new Handler(Looper.getMainLooper());
  h.postDelayed(()->{cover.setBackgroundColor(Color.WHITE);h.postDelayed(()->decor.removeView(cover),FLASH_PHASE_MS);},FLASH_PHASE_MS);
 }

 /** While touch is locked: close the notification shade the moment it opens (vendor panel lock is not usable by apps). */
 public static boolean collapseShade(Context c){
  boolean done=false;
  try{if(Build.VERSION.SDK_INT<31){c.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));done=true;}}catch(Throwable e){Diagnostics.failure("eink.shade.close",e);}
  try{Object bar=c.getSystemService("statusbar");bar.getClass().getMethod("collapsePanels").invoke(bar);done=true;}catch(Throwable e){Diagnostics.failure("eink.shade.collapse",e);}
  return done;
 }

 /** Our own dialogs open right now: losing focus to one of them is not the shade opening. */
 private static final java.util.Set<View> dialogs=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
 public static void trackDialog(android.app.Dialog d){
  if(d==null||d.getWindow()==null)return;
  View decor=d.getWindow().getDecorView();
  if(decor.isAttachedToWindow())dialogs.add(decor);
  decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   public void onViewAttachedToWindow(View v){dialogs.add(v);}
   public void onViewDetachedFromWindow(View v){dialogs.remove(v);}
  });
 }
 public static boolean ownDialogShowing(){for(View v:dialogs)if(v.isAttachedToWindow())return true;return false;}

 /** Reader text stroke on S4: 0 below 20sp, else 0.5px (normal) or 0.3px (thin). */
 public static float readerStroke(Context c,float textSizePx){
  if(!DeviceProfile.eink(c))return 0;
  float sp=textSizePx/c.getResources().getDisplayMetrics().scaledDensity;
  if(sp<20)return 0;
  return "thin".equals(c.getSharedPreferences("settings",0).getString("reader_weight","normal"))?.3f:.5f;
 }
}
