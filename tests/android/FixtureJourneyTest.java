package vn.nanase.hako.tests;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import vn.nanase.hako.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;

/** Runs real screens over the same seeded library. Every case is recorded before final verdict. */
public final class FixtureJourneyTest extends Instrumentation {
 MainActivity activity;Context context;boolean eink;int checks,failed;String profile;Bundle args;
 interface Step {void run()throws Exception;}
 void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);report("PASS "+why);}
 void report(String text){Bundle b=new Bundle();b.putString("stream",text+"\n");sendStatus(0,b);}
 void scenario(String name,Step step){try{step.run();report("CASE PASS "+name);}catch(Throwable e){failed++;report("CASE FAIL "+name+": "+e);try{shot("FAIL-"+name);}catch(Throwable capture){report("CAPTURE FAIL "+name+": "+capture.getClass().getSimpleName());}}}
 Object field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 void call(String name,Class<?>[] signature,Object...values)throws Exception{Method m=MainActivity.class.getDeclaredMethod(name,signature);m.setAccessible(true);final Throwable[] error={null};runOnMainSync(()->{try{m.invoke(activity,values);}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new Exception(error[0]);waitForIdleSync();}
 void waitFor(Callable<Boolean> predicate)throws Exception{long until=SystemClock.elapsedRealtime()+8000;while(!predicate.call()&&SystemClock.elapsedRealtime()<until){SystemClock.sleep(40);waitForIdleSync();}check(predicate.call(),"Asynchronous screen finishes before timeout");}
 View find(View v,String text){if(v instanceof TextView&&text.equals(((TextView)v).getText().toString()))return v;if(v instanceof android.view.ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++){View found=find(((ViewGroup)v).getChildAt(n),text);if(found!=null)return found;}return null;}
 View prefix(View v,String text){if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(text))return v;if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++){View found=prefix(((ViewGroup)v).getChildAt(n),text);if(found!=null)return found;}return null;}
 View matching(View v,String regex){if(v instanceof TextView&&((TextView)v).getText().toString().matches(regex))return v;if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++){View found=matching(((ViewGroup)v).getChildAt(n),regex);if(found!=null)return found;}return null;}
 // 1.0.2 S4 design (docs/S4_LAYOUT_102.md): unread count is a black badge with white text, natural width, at the right of the row.
 void unreadLabel()throws Exception{if(!eink)return;final String badgeText="\\d+ chưa đọc";waitFor(()->matching(root(),badgeText)!=null);TextView label=(TextView)matching(root(),badgeText);check(label.getBackground() instanceof android.graphics.drawable.GradientDrawable&&((android.graphics.drawable.GradientDrawable)label.getBackground()).getColor().getDefaultColor()==android.graphics.Color.BLACK,"S4 unread count is a black badge");check(label.getCurrentTextColor()==android.graphics.Color.WHITE,"S4 unread badge text is white");check(label.getWidth()<root().getWidth()-20,"S4 unread label uses its natural width");View row=(View)label.getParent();check(label.getRight()>=row.getWidth()-row.getPaddingRight()-2,"S4 unread badge sits at the right of its row");}
 // Book cards keep one frame size whatever the title length, so pages do not jump (docs/S4_DISPLAY_104.md).
 void sameFrames(String name)throws Exception{if(!eink)return;final ListView list=(ListView)field("currentList");waitFor(()->list.getChildCount()>0&&!list.isLayoutRequested());java.util.TreeSet<Integer> heights=new java.util.TreeSet<>();for(int n=0;n<list.getChildCount();n++)if(list.getFirstVisiblePosition()+n<list.getCount()-list.getFooterViewsCount())heights.add(list.getChildAt(n).getHeight());check(heights.size()==1,name+": every book frame has the same height "+heights);}
 View tagView(View v,String tag){if(tag.equals(v.getTag()))return v;if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++){View found=tagView(((ViewGroup)v).getChildAt(n),tag);if(found!=null)return found;}return null;}
 int screenTop(View v){int[] at=new int[2];v.getLocationOnScreen(at);return at[1];}
 int imageCount(View v){int result=v instanceof ImageView&&v.getVisibility()==View.VISIBLE?1:0;if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++)result+=imageCount(((ViewGroup)v).getChildAt(n));return result;}
 SettingsPages pager(View v){if(v instanceof SettingsPages)return (SettingsPages)v;if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++){SettingsPages p=pager(((ViewGroup)v).getChildAt(n));if(p!=null)return p;}return null;}
 Window evidenceWindow()throws Exception{Dialog dialog=(Dialog)field("settingsDialog");return dialog!=null&&dialog.isShowing()?dialog.getWindow():activity.getWindow();}
 void shot(String name)throws Exception{
  waitForIdleSync();Window window=evidenceWindow();View decor=window.getDecorView();
  waitFor(()->decor.isAttachedToWindow()&&decor.hasWindowFocus()&&decor.getWidth()>0&&decor.getHeight()>0&&!decor.isLayoutRequested());
  java.util.concurrent.CountDownLatch drawn=new java.util.concurrent.CountDownLatch(1);
  runOnMainSync(()->{decor.invalidate();decor.postOnAnimation(()->decor.postOnAnimation(drawn::countDown));});
  if(!drawn.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("No rendered frame for "+name);
  if(window!=evidenceWindow()||!decor.hasWindowFocus())throw new AssertionError("Wrong foreground window for "+name);
  android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(decor.getWidth(),decor.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
  java.util.concurrent.CountDownLatch copied=new java.util.concurrent.CountDownLatch(1);int[] result={-1};
  PixelCopy.request(window,image,value->{result[0]=value;copied.countDown();},new Handler(Looper.getMainLooper()));
  try{
   if(!copied.await(5,java.util.concurrent.TimeUnit.SECONDS)||result[0]!=PixelCopy.SUCCESS)throw new AssertionError("Window capture failed for "+name+": "+result[0]);
   if(window!=evidenceWindow()||!decor.hasWindowFocus())throw new AssertionError("Window changed while capturing "+name);
   File dir=new File(context.getFilesDir(),"lab-evidence");dir.mkdirs();
   try(FileOutputStream out=new FileOutputStream(new File(dir,profile+"-"+name+".png"))){if(!image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))throw new IOException("Capture was not saved");}
   try(FileOutputStream out=new FileOutputStream(new File(dir,profile+"-"+name+".window.txt"))){out.write(("capture=PixelCopy-window\nname="+name+"\nprofile="+profile+"\nwindow="+(window==activity.getWindow()?"activity":"dialog")+"\nsize="+image.getWidth()+"x"+image.getHeight()+"\n").getBytes("UTF-8"));}
  }finally{image.recycle();}
 }

 View root(){return activity.getWindow().getDecorView();}
 /** Runs a MainActivity method on the calling (main) thread. */
 void call0(String name,Object...values){try{for(Method m:MainActivity.class.getDeclaredMethods())if(m.getName().equals(name)&&m.getParameterTypes().length==values.length){m.setAccessible(true);m.invoke(activity,values);return;}throw new NoSuchMethodException(name);}catch(Exception e){throw new RuntimeException(e);}}
 Object fieldOf(Object owner,Class<?> type,String name)throws Exception{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
 void holdVolumeUp(){
  long down=SystemClock.uptimeMillis();
  runOnMainSync(()->activity.dispatchKeyEvent(new KeyEvent(down,down,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_VOLUME_UP,0)));
  SystemClock.sleep(850);
  runOnMainSync(()->activity.dispatchKeyEvent(new KeyEvent(down,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_VOLUME_UP,0)));
  waitForIdleSync();
 }
 void readerTools(NativeReader reader)throws Exception{
  Field listener=NativeReader.class.getDeclaredField("listener");listener.setAccessible(true);
  Field page=NativeReader.class.getDeclaredField("page");page.setAccessible(true);int before=page.getInt(reader);
  runOnMainSync(()->{try{((NativeReader.Listener)listener.get(reader)).toolbar();}catch(Exception e){throw new RuntimeException(e);}});
  View top=(View)field("topBar"),bottom=(View)field("bar");
  waitFor(()->top.getHeight()>0&&bottom.getHeight()>0);
  int target=Math.round(48*context.getResources().getDisplayMetrics().density);
  check(bottom.getHeight()>=target,"Reader bottom tools retain a full touch target");
  ViewGroup row=(ViewGroup)bottom;for(int n=0;n<row.getChildCount();n++)check(row.getChildAt(n).getHeight()>=target,"Every reader action is visible and touchable");
  int[] a=new int[2],b=new int[2];top.getLocationOnScreen(a);bottom.getLocationOnScreen(b);
  check(a[1]+top.getHeight()<=b[1],"Reader toolbars do not overlap each other");
  check(page.getInt(reader)==before,"Showing tools does not repaginate or move the reader");if(eink){check(tagged(top,"tool_label")==0&&tagged(bottom,"tool_label")==0,"S4 reader tools are icons only");check(squareCells(top)==6&&squareCells(bottom)==6,"S4 reader tools are six square cells per bar");check(described(top,"Menu đọc")==null&&described(top,"Làm mới màn")!=null,"S4 reader bar has screen refresh instead of the menu");}shot("reader-tools");
  call("hideToolbar",new Class<?>[]{});check(top.getVisibility()==View.GONE&&bottom.getVisibility()==View.GONE,"Both reading toolbars dismiss together");
  check(page.getInt(reader)==before,"Hiding tools preserves the page");
 }
 // Window focus moves asynchronously. A panel dismissed before it ever received focus lets a later shot() see the activity's stale focus, then lose and regain it mid-capture (hakoapp-a73). Settle focus on the panel, dismiss it, and wait for it to detach.
 void closePanel()throws Exception{Dialog d=(Dialog)field("settingsDialog");if(d!=null&&d.isShowing()){View panel=d.getWindow().getDecorView();waitFor(panel::hasWindowFocus);runOnMainSync(d::dismiss);waitFor(()->!panel.isAttachedToWindow());}waitForIdleSync();}
 void pagePanel(String name)throws Exception{Dialog d=(Dialog)field("settingsDialog");check(d!=null&&d.isShowing(),name+" is open");SettingsPages p=pager(d.getWindow().getDecorView());shot(name+"-1");if(eink){check(p!=null,name+" uses S4 whole-content pager");View panelRoot=d.getWindow().getDecorView();check(panelRoot.getHeight()==displayHeight(),name+" panel uses the whole screen");View backKey=described(panelRoot,"Quay lại");check(backKey!=null&&!backKey.getSystemGestureExclusionRects().isEmpty(),name+" back button is kept from the edge back-swipe");check((panelRoot.getSystemUiVisibility()&View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)!=0,name+" panel hides the bars sticky, so a tap is never spent on revealing them");check(inkFaults(panelRoot)==0,name+" panel text is black or white without anti-aliasing");check(find(panelRoot,"Đóng")==null&&described(panelRoot,"Quay lại")!=null,name+" panel has one close control");View prev=find(panelRoot,"← Trước");int total=pageCount(p.viewport());check(total>1?prev!=null&&prev.isShown():prev==null||!prev.isShown(),name+" page buttons only when there is more than one page ("+total+")");ViewGroup rows=(ViewGroup)((ViewGroup)p.viewport().getChildAt(0)).getChildAt(0);Field breaksField=p.viewport().getClass().getDeclaredField("pages");breaksField.setAccessible(true);List<Integer> breaks=new ArrayList<>((List<Integer>)breaksField.get(p.viewport()));for(int pg=0;pg<total;pg++){int top=p.viewport().getScrollY(),bottom=pg+1<breaks.size()?breaks.get(pg+1):top+p.viewport().getHeight();for(int r=0;r<rows.getChildCount();r++){View row=rows.getChildAt(r);if(row.getVisibility()==View.VISIBLE&&row.getTop()>=top&&row.getTop()<bottom&&row.getHeight()<=p.viewport().getHeight())check(row.getBottom()<=bottom,name+" page "+(pg+1)+" row "+r+" is whole ("+row.getBottom()+"<="+bottom+")");}runOnMainSync(()->p.turn(1));waitForIdleSync();}runOnMainSync(()->{for(int back=0;back<total;back++)p.turn(-1);});waitForIdleSync();int[] y={0};runOnMainSync(()->{p.turn(1);y[0]=p.viewport().getScrollY();});waitForIdleSync();check(y[0]>=0,name+" page key is handled by panel");shot(name+"-2");}closePanel();}
 // S4 1.0.4 (docs/superpowers/specs/2026-12-02-s4-display-104-design.md): ink, full screen, refresh, shade, reader layout A.
 int inkFaults(View v){int bad=0;if(v.getVisibility()!=View.VISIBLE)return 0;if(v instanceof TextView){TextView t=(TextView)v;int c=t.getCurrentTextColor();float min=EinkStyle.MIN_TEXT_SP*t.getResources().getDisplayMetrics().scaledDensity-.5f;if(t.getText().length()>0&&(!t.getPaint().isAntiAlias()||t.getTextSize()<min||(c!=android.graphics.Color.BLACK&&c!=android.graphics.Color.WHITE))){bad++;report("INK "+t.getText()+" aa="+t.getPaint().isAntiAlias()+" size="+t.getTextSize()+" color="+Integer.toHexString(c));}}if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++)bad+=inkFaults(((ViewGroup)v).getChildAt(n));return bad;}
 View described(View v,String label){CharSequence said=v.getContentDescription();if(said!=null&&label.contentEquals(said)&&v.isShown())return v;if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++){View f=described(((ViewGroup)v).getChildAt(n),label);if(f!=null)return f;}return null;}
 int squareCells(View bar){int n=0;ViewGroup g=(ViewGroup)bar;View tail=g.getChildAt(g.getChildCount()-1);ViewGroup row=tail instanceof ViewGroup?(ViewGroup)tail:g;for(int i=0;i<row.getChildCount();i++){View c=row.getChildAt(i);if(Math.abs(c.getWidth()-c.getHeight())<=2)n++;else report("CELL "+c.getContentDescription()+" "+c.getWidth()+"x"+c.getHeight());}return n;}
 String drawTimes="";
 /** What each view showed at a draw, so a second frame can be traced to the view that changed. */
 void signature(View v,String path,java.util.List<String> out){out.add(path+" "+v.getClass().getSimpleName()+" "+v.getLeft()+","+v.getTop()+","+v.getRight()+","+v.getBottom()+" vis="+v.getVisibility()+" dirty="+v.isDirty()+(v instanceof TextView?" '"+((TextView)v).getText()+"'":""));if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)signature(((ViewGroup)v).getChildAt(i),path+"."+i,out);}
 int draws(Runnable change)throws Exception{final int[] n={0};final View decor=root();final long from=SystemClock.uptimeMillis();drawTimes="";final java.util.List<java.util.List<String>> seen=new java.util.ArrayList<>();ViewTreeObserver.OnDrawListener l=()->{n[0]++;drawTimes+=" "+(SystemClock.uptimeMillis()-from)+"ms";if(seen.size()<2){java.util.List<String> now=new java.util.ArrayList<>();signature(decor,"0",now);seen.add(now);}};runOnMainSync(()->decor.getViewTreeObserver().addOnDrawListener(l));runOnMainSync(change);waitForIdleSync();SystemClock.sleep(800);waitForIdleSync();runOnMainSync(()->decor.getViewTreeObserver().removeOnDrawListener(l));if(seen.size()>1){java.util.List<String> a=seen.get(0),b=seen.get(1);int shown=0;for(String x:b)if(!a.contains(x)&&shown++<25)report("FRAME2 now "+x);for(String x:a)if(!b.contains(x)&&shown++<50)report("FRAME2 was "+x);if(shown==0)report("FRAME2 no view differs");}return n[0];}
 int tagged(View v,String tag){int n=tag.equals(v.getTag())&&v.isShown()?1:0;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)n+=tagged(((ViewGroup)v).getChildAt(i),tag);return n;}
 int displayHeight(){android.util.DisplayMetrics m=new android.util.DisplayMetrics();activity.getDisplay().getRealMetrics(m);return m.heightPixels;}
 int intField(Object owner,Class<?> type,String name)throws Exception{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.getInt(owner);}
 void setInt(String name,int value)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);f.setInt(activity,value);}
 int pageCount(ScrollView v)throws Exception{Method m=v.getClass().getDeclaredMethod("pageCount");m.setAccessible(true);return (Integer)m.invoke(v);}
 List<?> pagesOf(NativeReader r)throws Exception{Field f=NativeReader.class.getDeclaredField("pages");f.setAccessible(true);return (List<?>)f.get(r);}
 int flashColor(View cover){return ((android.graphics.drawable.ColorDrawable)cover.getBackground()).getColor();}
 void shadeCase(boolean expectCollapse,String why)throws Exception{int before=(Integer)field("shadeCollapses");runOnMainSync(()->activity.onWindowFocusChanged(false));runOnMainSync(()->activity.onWindowFocusChanged(true));int after=(Integer)field("shadeCollapses");check(after==before+(expectCollapse?1:0),why);}
 int iconKind(View v)throws Exception{Field f=IconButton.class.getDeclaredField("kind");f.setAccessible(true);return f.getInt(v);}
 int sameKind(View v,int kind)throws Exception{int n=v instanceof IconButton&&v.isShown()&&iconKind(v)==kind?1:0;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)n+=sameKind(((ViewGroup)v).getChildAt(i),kind);return n;}
 void screenChecks(String name)throws Exception{screenChecks(name,null);}
 void screenChecks(String name,String title)throws Exception{waitForIdleSync();if(!eink){check(tagged(root(),EinkStyle.STATUS_TAG)==0,name+": phone keeps its layout (no S4 status cell)");return;}
  check(inkFaults(root())==0,name+": every S4 text is black or white and not anti-aliased");
  check(root().getHeight()==displayHeight(),name+": S4 uses the whole screen ("+root().getHeight()+"/"+displayHeight()+")");
  check(matching(root(),"\\d\\d:\\d\\d · (\\d+|\\?)%")!=null&&tagged(root(),EinkStyle.STATUS_TAG)==1,name+": header shows time and battery once");
  check(matching(root(),".*chuẩn bị \\d+ms.*")==null,name+": no preparation timing text on screen");
  View refresh=described(root(),"Làm mới màn");check(refresh!=null&&sameKind(root(),iconKind(refresh))==1,name+": screen refresh icon is unlike every other icon");
  if(title!=null){TextView t=(TextView)find(root(),title);check(t!=null&&t.isShown()&&t.getLineCount()==1&&t.getWidth()>=t.getPaint().measureText(title)-1,name+": screen title '"+title+"' is whole on one line");}}
 public void onCreate(Bundle values){args=values;super.onCreate(values);start();}
 public void onStart(){Bundle output=new Bundle();try{
  context=getTargetContext();if(!"vn.nanase.hako.qa".equals(context.getPackageName()))throw new SecurityException("Never seed or clear the production application");
  eink=Boolean.parseBoolean(args.getString("eink","true"));profile=(eink?"s4":"phone")+"-font"+context.getResources().getConfiguration().fontScale;
  check(context.checkCallingOrSelfPermission("android.permission.INTERNET")==PackageManager.PERMISSION_DENIED,"Lab APK has no network permission");
  Class.forName("vn.nanase.hako.FixtureLibrary").getMethod("seed",Context.class,boolean.class).invoke(null,context,eink);
  Store store=Store.get(context);
  scenario("inventory",()->{check(store.books().size()==4,"Four complete fixture novels share one Store");check(store.chapters("ai-dich-999911").size()==1500,"Large catalog has 1,500 chapter entries");check(store.readable("truyen-999910-2"),"Fixture content passes real cache validation");check(!store.readable("truyen-999913-1"),"Missing local content is not reported downloaded");});
  scenario("local-upload-outbox",()->{String result=(String)Class.forName("vn.nanase.hako.FixtureUploadProbe").getMethod("run",Context.class).invoke(null,context);check(result.contains("hash-verified-ACK"),"Android file outbox survives disconnect, gives position priority and requires a real receipt");});
  activity=(MainActivity)startActivitySync(new Intent().setClassName(context.getPackageName(),"vn.nanase.hako.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
  scenario("home",()->{call("library",new Class<?>[]{});check(find(root(),"Đọc tiếp")!=null&&find(root(),"Cài đặt")!=null,"Home exposes reading and settings");shot("home");if(eink){runOnMainSync(()->activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_VOLUME_DOWN)));runOnMainSync(()->activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_VOLUME_DOWN)));shot("home-next");}});
  scenario("s4-display",()->{
   call("library",new Class<?>[]{});screenChecks("home","HAKO POCKET");
   call("bookList",new Class<?>[]{boolean.class},false);waitFor(()->field("currentList")!=null&&((ListView)field("currentList")).getCount()>0);screenChecks("recent","Vừa đọc");
   call("bookList",new Class<?>[]{boolean.class},true);waitFor(()->field("currentList")!=null&&((ListView)field("currentList")).getCount()>0);screenChecks("shelf","Tủ sách");
   if(!eink)return;
   // Each frame is a panel refresh: a screen change must reach the panel once, already styled (owner saw every screen load twice).
   int homeDraws=draws(()->call0("library"));check(homeDraws==1,"Going to home draws one frame ("+homeDraws+") at"+drawTimes);
   int shelfDraws=draws(()->call0("bookList",true));check(shelfDraws==1,"Opening the shelf draws one frame ("+shelfDraws+") at"+drawTimes);
   call("library",new Class<?>[]{});waitForIdleSync();SystemClock.sleep(800);
   {final TextView words=(TextView)field("status");String[] was={""};runOnMainSync(()->{was[0]=String.valueOf(words.getText());words.setText("");});check(tagged(root(),"status_bar")==0,"Empty status strip takes no room");
    runOnMainSync(()->words.setText("Đang tải"));check(tagged(root(),"status_bar")==1,"Status strip comes back when it has words");runOnMainSync(()->words.setText(was[0]));}
   // S4 dialogs: the button bar keeps its identity (and with it the frame background) after the e-ink scroll swap.
   {call("searchDialog",new Class<?>[]{});waitFor(EinkStyle::ownDialogShowing);waitForIdleSync();java.lang.reflect.Field open=EinkStyle.class.getDeclaredField("dialogs");open.setAccessible(true);
    int bar=context.getResources().getIdentifier("buttonPanel","id","android");boolean found=false;for(Object d:(java.util.Set<?>)open.get(null))if(((View)d).isAttachedToWindow()&&((View)d).findViewById(bar)!=null)found=true;
    check(found,"S4 dialog button bar survives the scroll swap");sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitFor(()->!EinkStyle.ownDialogShowing());}
   call("bookList",new Class<?>[]{boolean.class},true);waitFor(()->field("currentList")!=null&&((ListView)field("currentList")).getCount()>0);
   final View refresh=described(root(),"Làm mới màn");check(refresh!=null,"Header has the screen refresh button");
   final ViewGroup decor=(ViewGroup)root();runOnMainSync(refresh::performClick);final View cover=decor.findViewWithTag(EinkStyle.FLASH_TAG);
   check(cover!=null&&flashColor(cover)==android.graphics.Color.BLACK,"Refresh starts with a black frame");
   waitFor(()->flashColor(cover)==android.graphics.Color.WHITE);check(flashColor(cover)==android.graphics.Color.WHITE,"Then a white frame");
   waitFor(()->decor.findViewWithTag(EinkStyle.FLASH_TAG)==null);check(decor.findViewWithTag(EinkStyle.FLASH_TAG)==null,"Then the screen is back");
   android.content.SharedPreferences p=context.getSharedPreferences("settings",0);int oldEvery=p.getInt("eink_refresh_pages",10);
   try{
    call("openChapter",new Class<?>[]{String.class,String.class},"truyen-999910","truyen-999910-2");waitFor(()->field("nativeReader")!=null);final NativeReader reader=(NativeReader)field("nativeReader");waitFor(()->reader.getHeight()>0);waitForIdleSync();
    check(intField(reader,NativeReader.class,"headerHeight")==0,"S4 reader has no header line");
    check(intField(reader,NativeReader.class,"topGap")>0,"S4 reader keeps room above the first line");
    {android.text.TextPaint body=(android.text.TextPaint)fieldOf(reader,NativeReader.class,"paint");check(body.isAntiAlias()&&body.getStyle()==android.graphics.Paint.Style.FILL&&!body.isSubpixelText(),"S4 reader text is smoothed with no extra outline");}
    check(root().getHeight()==displayHeight(),"S4 reader uses the whole screen");
    runOnMainSync(()->reader.jump(false));waitForIdleSync();
    check(intField(reader,NativeReader.class,"titleBand")>0&&intField(reader,NativeReader.class,"page")==0,"Chapter title is drawn on the chapter's first page");shot("reader-first-page");
    int pagesInChapter=pagesOf(reader).size();check(pagesInChapter>=4,"Fixture chapter has room for three page turns ("+pagesInChapter+")");
    p.edit().putInt("eink_refresh_pages",3).commit();setInt("refreshTurns",0);int flashes=0;
    for(int turn=1;turn<=3;turn++){runOnMainSync(()->activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_VOLUME_DOWN)));runOnMainSync(()->activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_VOLUME_DOWN)));waitForIdleSync();if(decor.findViewWithTag(EinkStyle.FLASH_TAG)!=null)flashes++;if(turn<3)check((Integer)field("refreshTurns")==turn,"Page turn "+turn+" is counted");}
    check(flashes==1&&(Integer)field("refreshTurns")==0,"Every N page turns give exactly one automatic refresh (flashes="+flashes+", counter="+field("refreshTurns")+", page="+intField(reader,NativeReader.class,"page")+")");
    check(intField(reader,NativeReader.class,"page")>0,"Later pages are reached");
    {java.util.List<?> at=pagesOf(reader);int pg=intField(reader,NativeReader.class,"page");if(pg+1<at.size()){android.text.Layout lay=(android.text.Layout)fieldOf(reader,NativeReader.class,"layout");int first=(Integer)at.get(pg),end=(Integer)at.get(pg+1);int room=reader.getHeight()-intField(reader,NativeReader.class,"footerHeight")-intField(reader,NativeReader.class,"topGap");float spread=reader.lineSpread(first,end,room);float last=lay.getLineBottom(end-1)-lay.getLineTop(first)+spread*(end-first-1);check(last>=room-1&&last<=room+0.5f,"A full page ends on the bottom edge (last="+last+", room="+room+", spread="+spread+")");}}waitFor(()->decor.findViewWithTag(EinkStyle.FLASH_TAG)==null);shot("reader-later-page");
    call("toggleTouchLock",new Class<?>[]{});
    try{
     shadeCase(true,"Locked: losing focus to the shade closes it");
     call("readerMenu",new Class<?>[]{});waitFor(EinkStyle::ownDialogShowing);check(EinkStyle.ownDialogShowing(),"Own menu is open while locked");
     shadeCase(false,"Locked: our own dialog does not trigger shade closing");
     sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitFor(()->!EinkStyle.ownDialogShowing());
    }finally{if((Boolean)field("touchLocked"))call("toggleTouchLock",new Class<?>[]{});}
    shadeCase(false,"Unlocked: the shade is left alone");
    call("hideToolbar",new Class<?>[]{});sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitFor(()->field("nativeReader")==null);waitForIdleSync();
    check(field("nativeReader")==null&&!EinkStyle.ownDialogShowing(),"Back from the reader returns without the exit dialog");
   }finally{p.edit().putInt("eink_refresh_pages",oldEvery).commit();call("library",new Class<?>[]{});}
  });
  scenario("persisted-lock-home-recovery",()->{
   call("library",new Class<?>[]{});
   try{
    call("toggleTouchLock",new Class<?>[]{});
    check((Boolean)field("touchLocked"),"Lock is active on Home before restarting");
    MainActivity previous=activity;runOnMainSync(previous::finish);waitForIdleSync();
    activity=(MainActivity)startActivitySync(new Intent().setClassName(context.getPackageName(),"vn.nanase.hako.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
    check((Boolean)field("touchLocked"),"Restart restores the persisted lock being tested");
    holdVolumeUp();
    check(!(Boolean)field("touchLocked")&&!context.getSharedPreferences("settings",0).getBoolean("touch_lock",true),"Volume Up hold unlocks Home after restart and persists recovery");
    call("toggleTouchLock",new Class<?>[]{});holdVolumeUp();check(!(Boolean)field("touchLocked"),"Release after unlocking resets the key for another recovery hold");
    call("settings",new Class<?>[]{});check(((Dialog)field("settingsDialog")).isShowing(),"Recovered Home can open its settings panel");closePanel();shot("home-unlocked");
   }finally{if((Boolean)field("touchLocked"))call("toggleTouchLock",new Class<?>[]{});}
  });
  scenario("personal-lists",()->{for(boolean shelf:new boolean[]{false,true}){call("bookList",new Class<?>[]{boolean.class},shelf);waitFor(()->field("currentList")!=null&&((ListView)field("currentList")).getCount()>0);sameFrames(shelf?"shelf":"recent");shot(shelf?"shelf":"recent");}for(boolean complete:new boolean[]{false,true}){call("frequentList",new Class<?>[]{boolean.class},complete);waitFor(()->field("currentList")!=null&&((ListView)field("currentList")).getCount()>0);unreadLabel();sameFrames(complete?"saved":"favorite");shot(complete?"saved":"favorite");}});
  scenario("discovery",()->{call("onlineList",new Class<?>[]{String.class,String.class},"Mới cập nhật","https://docln.sbs/danh-sach?truyendich=1&sapxep=capnhat");waitFor(()->((ListView)field("currentList")).getAdapter()!=null);ListView list=(ListView)field("currentList");check(list.getCount()-list.getFooterViewsCount()==4,"Discovery renders all prepared fixture rows");check(eink?imageCount(root())==0:imageCount(root())>0,"Image capability matches device profile");sameFrames("discover");if(eink){View download=described(list.getChildAt(0),"Tải chữ");check(download!=null,"Discovery card keeps its download button");ViewGroup column=(ViewGroup)download.getParent();check(column.getChildCount()==2&&column.getChildAt(1)==download&&download.getTop()>=column.getChildAt(0).getBottom(),"Discovery buttons are stacked beside the text");}shot("discover");});
  scenario("search",()->{call("searchStories",new Class<?>[]{String.class},"mau");waitFor(()->((ListView)field("currentList")).getAdapter()!=null);check(((ListView)field("currentList")).getCount()>0,"Search opens prepared results without Hako");shot("search");call("searchStories",new Class<?>[]{String.class},"rong");waitFor(()->((ListView)field("currentList")).getAdapter()!=null);ListView empty=(ListView)field("currentList");check(empty.getCount()-empty.getFooterViewsCount()==0,"Empty results remain distinct from failure");check(empty.getEmptyView()!=null,"Empty results have an explanatory view");shot("search-empty");});
  scenario("source-error",()->{call("onlineList",new Class<?>[]{String.class,String.class},"Chưa có cache","https://docln.sbs/danh-sach?page=999");waitFor(()->field("listLoadStatus")!=null&&!((TextView)field("listLoadStatus")).getText().toString().startsWith("Đang mở"));ListView list=(ListView)field("currentList");check(list.getEmptyView()!=null,"Cold/offline failure has explanation instead of blank list");shot("source-error");});
  scenario("long-detail",()->{Store.Book book=store.book("ai-dich-999911");call("openStoryInfo",new Class<?>[]{HakoParser.Link.class,boolean.class},new HakoParser.Link(book.id,book.title,book.url),false);waitFor(()->field("currentStoryInfo")!=null&&((StoryInfo)field("currentStoryInfo")).id.equals(book.id)&&((StoryInfo)field("currentStoryInfo")).summary.length()>2000);check(((StoryInfo)field("currentStoryInfo")).summary.length()>2000,"Full synopsis is retained");check(find(root(),book.title)!=null,"Full novel title is present");shot("detail");if(eink){call("showStorySection",new Class<?>[]{String.class},"Giới thiệu");check(pager(root())!=null,"Long synopsis is paged on S4");SettingsPages pages=pager(root());ScrollView port=pages.viewport();View synopsis=tagView(root(),"reader_synopsis"),read=matching(root(),"Đọc (ngay|tiếp)");waitFor(()->port.getHeight()>0&&synopsis.getHeight()>0&&!root().isLayoutRequested());int readTop=screenTop(read);check(readTop>=screenTop(port)+port.getHeight()&&readTop+read.getHeight()<=root().getHeight(),"Read button is docked below the pages");View next=find(pages,"Trang sau →");check(next!=null&&next.isShown()&&next.isEnabled(),"A button turns to the rest of the synopsis");View back=find(pages,"← Trang trước");check(back!=null&&((TextView)back).getLineCount()==1&&((TextView)next).getLineCount()==1&&screenTop(back)==screenTop(next),"Both page buttons are one line and level");runOnMainSync(next::performClick);waitForIdleSync();check(port.getScrollY()>0,"The button reaches the next synopsis page");check(screenTop(synopsis)<screenTop(port)+port.getHeight()&&screenTop(synopsis)+synopsis.getHeight()>screenTop(port),"The next page shows the synopsis even after a very long title and many tags");check(screenTop(read)==readTop,"Read button does not move between pages");shot("synopsis-next");Store.Book usual=store.book("truyen-999910");call("openStoryInfo",new Class<?>[]{HakoParser.Link.class,boolean.class},new HakoParser.Link(usual.id,usual.title,usual.url),false);waitFor(()->field("currentStoryInfo")!=null&&((StoryInfo)field("currentStoryInfo")).id.equals(usual.id)&&((StoryInfo)field("currentStoryInfo")).summary.contains("truyện mẫu"));SettingsPages shortPages=pager(root());View intro=tagView(root(),"reader_synopsis");waitFor(()->shortPages.viewport().getHeight()>0&&intro.getHeight()>0&&!root().isLayoutRequested());check(screenTop(intro)<screenTop(shortPages.viewport())+shortPages.viewport().getHeight(),"An ordinary story starts its synopsis on the first page");shot("detail-usual");}call("contents",new Class<?>[]{Store.Book.class},book);waitForIdleSync();shot("toc");});
  scenario("read-search-settings-retain",()->{String id="truyen-999910",cid=id+"-2";call("openChapter",new Class<?>[]{String.class,String.class},id,cid);waitFor(()->field("nativeReader")!=null);NativeReader reader=(NativeReader)field("nativeReader");final int[] match={-1};runOnMainSync(()->match[0]=reader.findText("MỐC ĐỒNG BỘ HAI MÁY",0));check(match[0]>=0,"In-chapter search locates Vietnamese content in real reader");runOnMainSync(()->check(reader.findText("không-tồn-tại-123",0)<0,"Missing phrase does not move or invent a result"));shot("reader-search");readerTools(reader);call("readingSettings",new Class<?>[]{});pagePanel("reading-settings");call("searchInChapter",new Class<?>[]{});pagePanel("find-panel");call("library",new Class<?>[]{});waitFor(()->store.book(id).current.equals(cid));check(store.html(cid).isFile()&&store.readable(cid),"Leaving chapter retains valid local text");});
  scenario("reader-lock-volume-disabled",()->{
   android.content.SharedPreferences p=context.getSharedPreferences("settings",0);boolean old=p.getBoolean("reader_volume",true);
   try{call("openChapter",new Class<?>[]{String.class,String.class},"truyen-999910","truyen-999910-2");waitFor(()->field("nativeReader")!=null);p.edit().putBoolean("reader_volume",false).commit();call("toggleTouchLock",new Class<?>[]{});holdVolumeUp();check(!(Boolean)field("touchLocked"),"Unlock works even when volume page turning is disabled");}
   finally{if((Boolean)field("touchLocked"))call("toggleTouchLock",new Class<?>[]{});p.edit().putBoolean("reader_volume",old).commit();call("library",new Class<?>[]{});}
  });
  scenario("app-panels",()->{call("downloadSettings",new Class<?>[]{});pagePanel("download-settings");call("connectionSettings",new Class<?>[]{});pagePanel("connection-settings");call("settings",new Class<?>[]{});pagePanel("settings-menu");});
  scenario("cold-cross-device-anchor",()->{Class<?> probe=Class.forName("vn.nanase.hako.FixtureAnchorProbe");int expected=(Integer)probe.getMethod("prepare",Context.class).invoke(null,context);try{call("openChapter",new Class<?>[]{String.class,String.class},"truyen-999991","");waitFor(()->field("nativeReader")!=null);probe.getMethod("verify",Context.class,int.class).invoke(null,context,expected);check(true,"Cold resume resolves logical text after file delivery even when image blocks differ");shot("cold-resume");}finally{call("library",new Class<?>[]{});java.util.concurrent.Future<?> saved=(java.util.concurrent.Future<?>)field("lastReaderSave");if(saved!=null)saved.get(10,java.util.concurrent.TimeUnit.SECONDS);probe.getMethod("clear",Context.class).invoke(null,context);}});
  scenario("cache-maintenance-safety",()->{String result=(String)Class.forName("vn.nanase.hako.FixtureCacheProbe").getMethod("run",Context.class).invoke(null,context);check(result.contains("anchors-and-history"),"Cache cleanup protects unique files, unfinished books, bookmarks, full downloads, current position and pending sync");});
  scenario("cleanup-entry",()->{android.content.pm.PackageInfo pkg=context.getPackageManager().getPackageInfo(context.getPackageName(),PackageManager.GET_ACTIVITIES);boolean lab=false;for(android.content.pm.ActivityInfo a:pkg.activities)if(a.name.equals("vn.nanase.hako.FixtureLabActivity"))lab=true;check(lab,"Isolated launcher exposes create and delete fixture actions");});
  if(activity!=null)runOnMainSync(activity::finish);
  output.putString("stream",(failed==0?"PASS TOTAL ":"FAIL TOTAL ")+checks+" fixture journey checks; failed cases="+failed+"\n");finish(failed==0?0:1,output);
 }catch(Throwable e){e.printStackTrace();output.putString("stream","FAIL fixture setup: "+e+"\n");finish(1,output);}}
}
