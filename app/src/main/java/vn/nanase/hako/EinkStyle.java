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
 /** Smallest text the panel shows cleanly (measured B14); anything smaller turns faint. */
 public static final int MIN_TEXT_SP=14;
 /** Icon for the screen refresh: unlike any other icon, so it is never mistaken for "update". */
 public static final int REFRESH_ICON=25;

 /** Text without anti-aliasing and only black or white ink. Safe to call repeatedly. */
 /** Line height for interface text with more than one line: 1.0 packed two-line titles together on the panel (owner photos). */
 public static final float UI_LINE=1.2f;
 public static void apply(View view){
  if(view==null||!DeviceProfile.eink(view.getContext()))return;
  applyTree(view);
 }
 /** True when something changed, so the caller can skip drawing the stale frame. */
 static boolean applyTree(View view){
  boolean changed=false;
  if(view instanceof TextView){
   TextView t=(TextView)view;
   if(t.getPaint().isAntiAlias()){t.getPaint().setAntiAlias(false);changed=true;}
   if(t.getPaint().isSubpixelText()){t.getPaint().setSubpixelText(false);changed=true;}
   float min=MIN_TEXT_SP*t.getResources().getDisplayMetrics().scaledDensity;
   if(t.getTextSize()<min-.5f){t.setTextSize(MIN_TEXT_SP);changed=true;}
   int color=t.getCurrentTextColor();
   if(color!=Color.BLACK&&color!=Color.WHITE){t.setTextColor(isLight(color)?Color.WHITE:Color.BLACK);changed=true;}
   if(t.getMaxLines()!=1&&t.getLineSpacingMultiplier()==1f&&t.getLineSpacingExtra()==0f){t.setLineSpacing(0,UI_LINE);changed=true;}
  }
  if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int n=0;n<g.getChildCount();n++)changed|=applyTree(g.getChildAt(n));}
  return changed;
 }
 /** Light text only exists on dark badges; everything else becomes black. */
 private static boolean isLight(int color){return (Color.red(color)+Color.green(color)+Color.blue(color))/3>=200;}

 private static final java.util.Set<View> watched=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
 /**
  * Keeps {@link #apply} true for views added later (lists, async screens). Runs before each draw and drops a frame
  * that would show the unstyled screen: on e-ink every frame is a panel refresh, and fixing the text after the first
  * draw made each screen appear twice (measured on the S4: two frames per screen change).
  * Call it with a window's decor view; one listener per window.
  */
 public static void watch(View root){
  if(root==null||!DeviceProfile.eink(root.getContext()))return;
  apply(root);
  if(!watched.add(root))return;
  final int[] row={0};
  // At most two frames are dropped in a row, so a view that keeps changing itself can never stop the screen from drawing.
  // A screen that changes its own layout right after laying out (page counts, hidden pager) is drawn once, when it has settled.
  root.getViewTreeObserver().addOnPreDrawListener(()->{boolean stale=applyTree(root)|root.isLayoutRequested();if(!stale||row[0]>=2){row[0]=0;return true;}row[0]++;restyled++;return false;});
 }
 /** Frames skipped because the screen was not styled yet (tests read it). */
 static int restyled;

 public static float iconStroke(Context c,int kind,float scale){
  // 1px looked best for lone lines, but inside a 24px icon it reads as gray on the panel (owner photos, 2026-12-02): every icon 2px.
  return 2f/Math.max(.01f,scale);
 }

 /** Whole screen for the app; the system bars only return on an edge swipe. */
 public static void immersive(Window window){
  if(window==null||!DeviceProfile.eink(window.getContext()))return;
  // The bezel hides the outermost pixel rows: keep a small edge so frames and the first text line are whole.
  View content=window.findViewById(android.R.id.content);
  if(content!=null){float d=window.getContext().getResources().getDisplayMetrics().density;int top=Math.round(4*d),bottom=Math.round(2*d);if(content.getPaddingTop()!=top||content.getPaddingBottom()!=bottom)content.setPadding(0,top,0,bottom);}
  if(Build.VERSION.SDK_INT>=30){
   window.setDecorFitsSystemWindows(false);
   WindowInsetsController ic=window.getInsetsController();
   if(ic==null)return;
   ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
   ic.hide(WindowInsets.Type.statusBars()|WindowInsets.Type.navigationBars());
   // A tap or a focus change brought the bars back for good on the S4 (owner photo): hide them again whenever they stay.
   View decor=window.getDecorView();
   if(barGuards.add(decor))decor.setOnApplyWindowInsetsListener((v,insets)->{
    if(insets.isVisible(WindowInsets.Type.statusBars())||insets.isVisible(WindowInsets.Type.navigationBars())){barReturns++;v.post(()->{WindowInsetsController again=v.getWindowInsetsController();if(again!=null)again.hide(WindowInsets.Type.statusBars()|WindowInsets.Type.navigationBars());});}
    return v.onApplyWindowInsets(insets);
   });
  }else{
   window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
  }
 }

 private static final java.util.Set<View> barGuards=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
 static int barReturns;
 /** Square frame drawn inside a control, with this much room on each side so neighbours never share a line. */
 public static int frameGap(Context c){return Math.round(3*c.getResources().getDisplayMetrics().density);}

 /** "15:23 · 87%", read when a screen is built; never on a timer (each redraw costs power on e-ink). */
 public static String deviceStatus(Context c){
  Intent bat=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
  int level=bat==null?-1:bat.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=bat==null?100:bat.getIntExtra(BatteryManager.EXTRA_SCALE,100);
  String time=new java.text.SimpleDateFormat("HH:mm",java.util.Locale.ROOT).format(new java.util.Date());
  return time+" · "+(level<0?"?":(level*100/Math.max(1,scale)))+"%";
 }

 /** Time and battery as one line of text, tagged so tests and screens find it. */
 public static TextView statusText(Context c){
  TextView text=new TextView(c);text.setTag(STATUS_TAG);text.setText(deviceStatus(c));text.setTextSize(MIN_TEXT_SP);text.setTextColor(Color.BLACK);text.setSingleLine(true);
  int pad=Math.round(4*c.getResources().getDisplayMetrics().density);text.setPadding(pad,0,pad,0);
  return text;
 }
 /** Screen refresh button, with time and battery beside it only where the header has room. Null on the phone. */
 public static View statusCell(Activity a,Runnable refresh,boolean withText){
  if(!DeviceProfile.eink(a))return null;
  LinearLayout cell=new LinearLayout(a);cell.setGravity(Gravity.CENTER_VERTICAL);
  if(withText)cell.addView(statusText(a),new LinearLayout.LayoutParams(-2,-2));
  int size=Math.round(48*a.getResources().getDisplayMetrics().density);
  cell.addView(new IconButton(a,REFRESH_ICON,"Làm mới màn",refresh!=null?refresh:()->flash(a)),new LinearLayout.LayoutParams(size,size));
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
