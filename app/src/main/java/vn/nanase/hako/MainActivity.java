package vn.nanase.hako;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class MainActivity extends Activity {
  public static class EinkDialog {
    public static AlertDialog show(Context context, String title, String message,
                                    String posLabel, Runnable onPos,
                                    String negLabel, Runnable onNeg) {
      AlertDialog.Builder b = new ReaderDialogBuilder(context);
      if(title!=null&&!title.isEmpty())b.setTitle(title);
      if(message!=null&&!message.isEmpty())b.setMessage(message);
      if(posLabel!=null)b.setPositiveButton(posLabel,(d,w)->{if(onPos!=null)onPos.run();});
      if(negLabel!=null)b.setNegativeButton(negLabel,(d,w)->{if(onNeg!=null)onNeg.run();});
      AlertDialog dialog=b.show();
      return dialog;
    }
  }

  private boolean touchLocked = false;
  private BroadcastReceiver powerReceiver;
  private android.net.ConnectivityManager.NetworkCallback networkCallback;


  private static volatile UiLibrarySnapshot readyLibrary;
  private volatile int chapterOpenRequest;
  private final ExecutorService libraryIo=Executors.newSingleThreadExecutor();
  private final Handler libraryHandler=new Handler(Looper.getMainLooper());
  private boolean libraryLoading=false,libraryReloadAgain=false;
  private Runnable libraryLoaded;
  private long libraryLoadStarted;
  private TextView listLoadStatus, libraryMetadata, homeBookTitle, homeBookHint, homeSummary, homeSyncState;
  private List<Store.Book> activeLibraryBooks;
  private ArrayAdapter<Store.Book> activeLibraryAdapter;
  private final Runnable libraryClock=new Runnable(){public void run(){
    if(isFinishing()||isDestroyed())return;
    // S4: no running seconds; a label changes only when its words change, so a still screen stays still.
    boolean eink=DeviceProfile.eink(MainActivity.this);
    if(listLoadStatus!=null&&SystemClock.elapsedRealtime()>=libraryActionUntil&&libraryLoading&&!Repository.busy.get()&&!Repository.pendingAll)setIfChanged(listLoadStatus,"Đọc dữ liệu cục bộ"+(eink?"":" · "+((SystemClock.elapsedRealtime()-libraryLoadStarted)/1000)+"s")+" · Giao diện vẫn dùng bản đã lưu");
    if(status!=null&&(Repository.busy.get()||Repository.pendingAll))setIfChanged(status,Repository.status+(eink?"":" · "+Math.max(0,(SystemClock.elapsedRealtime()-Repository.stageStarted)/1000)+"s"));
    if(libraryLoading||Repository.busy.get()||Repository.pendingAll)libraryHandler.postDelayed(this,DeviceProfile.eink(MainActivity.this)?5000:1000);
  }};
  private static void setIfChanged(TextView t,String value){if(!value.contentEquals(t.getText()))t.setText(value);}
  private void reloadLibrary(boolean force,Runnable after){
    if(!force&&readyLibrary!=null){if(after!=null)after.run();return;}
    if(after!=null)libraryLoaded=after;
    if(libraryLoading){if(force)libraryReloadAgain=true;return;}
    libraryLoading=true;libraryLoadStarted=SystemClock.elapsedRealtime();
    libraryHandler.removeCallbacks(libraryClock);libraryHandler.postDelayed(libraryClock,1000);
    libraryIo.execute(()->{
      UiLibrarySnapshot result=null;String error=null;
      try{result=LibraryState.refresh(this);}catch(Exception e){error=e.getMessage();}
      final UiLibrarySnapshot loaded=result;final String failure=error;
      runOnUiThread(()->{
        if(isFinishing()||isDestroyed())return;
        libraryLoading=false;
        if(loaded!=null){readyLibrary=loaded;refreshLibraryView();}
        Runnable done=libraryLoaded;libraryLoaded=null;
        if(done!=null&&loaded!=null)done.run();
        if(listLoadStatus!=null&&SystemClock.elapsedRealtime()>=libraryActionUntil&&!Repository.busy.get()&&!Repository.pendingAll)listLoadStatus.setText(loaded==null?"Không đọc được thư viện: "+failure:"Dữ liệu cục bộ sẵn · "+loaded.books.size()+" bộ · chuẩn bị "+loaded.loadMillis+"ms");
        if(libraryReloadAgain){libraryReloadAgain=false;reloadLibrary(false,()->refreshLibraryView());}
      });
    });
  }
  private Store.Book displayBook(String id){if(readyLibrary!=null)for(Store.Book b:readyLibrary.books)if(b.id.equals(id))return b;return null;}
  private List<Store.Book> libraryBooks(int mode){
    List<Store.Book> result=new ArrayList<>();
    if(readyLibrary==null)return result;
    List<Store.Book> indexed=readyLibrary.index(mode==1&&prefs.getBoolean("unreadOnly",false)?6:mode);if(indexed!=null)return new ArrayList<>(indexed);
    for(Store.Book b:readyLibrary.books){
      if(mode==1?b.followed&&(!prefs.getBoolean("unreadOnly",false)||hasNew(b)):
         mode==4?b.stamp>0:!b.id.equals("demo")&&(mode==3?(readyLibrary.summary(b).completedOffline||readyLibrary.summary(b).sharedComplete):store.favorite(b)))result.add(b);
    }
    if(mode==1)result.sort(readyLibrary::compareShelf);
    if(mode==4)result.sort((a,b)->{int n=Long.compare(b.stamp,a.stamp);return n!=0?n:a.id.compareTo(b.id);});
    if(mode==2||mode==3)result.sort((a,b)->{int n=Integer.compare(b.visits,a.visits);if(n!=0)return n;n=Long.compare(b.stamp,a.stamp);return n!=0?n:a.title.compareToIgnoreCase(b.title);});
    return result;
  }
  private String libraryMetadataText(int mode,int count){
    if(mode==1){
      if(Repository.shelfUpdating)return "Đang cập nhật tủ sách từ HAKO…";
      long stamp=readyLibrary==null?0:readyLibrary.lastShelfSync;
      return (stamp>0?"Đã cập nhật lúc "+formatVnDate(stamp,"HH:mm dd/MM/yyyy"):"Chưa cập nhật tủ sách")+" · "+count+" bộ";
    }
    if(mode==4)return "Lịch sử đọc dùng chung · "+count+" bộ";
    return (mode==3?"Đã lưu tại máy này hoặc thiết bị khác · ":"Đọc nhiều trước · Truyện ghim để dễ tìm · ")+count+" bộ";
  }
  private void refreshLibraryView(){
    if(homeSummary!=null){Store.Book recent=displayBook(prefs.getString("lastBook",""));homeSummary.setText(recent==null?"Chọn truyện để đọc · Đồng bộ trước khi tắt Wi-Fi":"Đọc tiếp: "+recent.title);if(homeBookTitle!=null)homeBookTitle.setText(recent==null?"Chọn câu chuyện tiếp theo":recent.title);if(homeBookHint!=null)homeBookHint.setText(recent==null?"Mở thư viện hoặc khám phá truyện mới":"Chạm để trở lại vị trí đã lưu");}

    if(readyLibrary==null||activeLibraryAdapter==null||libraryListMode==0)return;
    // Keep the same root, header, viewport and scroll anchor during background updates.
    List<Store.Book> updated=libraryBooks(libraryListMode);
    boolean sameOrder=activeLibraryBooks!=null&&activeLibraryBooks.size()==updated.size();
    if(sameOrder)for(int i=0;i<updated.size();i++)if(!activeLibraryBooks.get(i).id.equals(updated.get(i).id)){sameOrder=false;break;}
    boolean changed=false;
    if(sameOrder){for(int i=0;i<updated.size();i++)if(activeLibraryBooks.get(i)!=updated.get(i)){activeLibraryBooks.set(i,updated.get(i));changed=true;}}
    else{activeLibraryAdapter.setNotifyOnChange(false);activeLibraryAdapter.clear();activeLibraryAdapter.addAll(updated);changed=true;Diagnostics.count("ui.list_rebuild");}
    if(changed){activeLibraryAdapter.notifyDataSetChanged();Diagnostics.count("ui.list_notify");}
    if(libraryMetadata!=null)libraryMetadata.setText(libraryMetadataText(libraryListMode,updated.size()));
  }
  private void openLibraryList(int mode){
    if(mode==1||mode==4)renderBookList(mode==1);
    else renderFrequentList(mode==3);
    // Home already preloads the snapshot. Navigation uses it immediately.
    reloadLibrary(false,null);
    libraryHandler.removeCallbacks(libraryClock);libraryHandler.postDelayed(libraryClock,1000);
  }
  private int libraryLineHeight(TextView view){
    android.graphics.Paint.FontMetricsInt fm=view.getPaint().getFontMetricsInt();
    return fm.bottom-fm.top+dp(4);
  }
  private Runnable importedFontDraft;private Dialog fontImportPanel;
  private String libraryActionText="";private long libraryActionUntil;
  private void showActionFeedback(String text){if(nativeReader!=null)nativeReader.setNotice(text);else if(libraryCounter!=null){counterNote=text==null?"":text;updateCounter();}else if(listLoadStatus!=null)listLoadStatus.setText(text);else if(status!=null)status.setText(text);}
  private void libraryAction(String begun,Callable<?> work,String finished){final int token=generation;final String affected=bookId;final boolean detail=storyInformation,chapterScreen=!chapterId.isEmpty();final String section=tocSection;final int first=currentList==null?0:currentList.getFirstVisiblePosition(),offset=currentList==null||currentList.getChildAt(0)==null?0:currentList.getChildAt(0).getTop();final StoryInfo previousInfo=currentStoryInfo;libraryActionText=begun;libraryActionUntil=Long.MAX_VALUE;showActionFeedback(begun);
    io.execute(()->{String result;TocState.Entry fresh=null;List<VolumeGroup> groups=null;StoryInfo info=null;try{work.call();readyLibrary=LibraryState.refresh(this);if(!affected.isEmpty()&&!chapterScreen){fresh=TocState.peek(affected);if(fresh==null)fresh=TocState.refresh(this,affected);groups=preparedGroups(fresh);if(detail)try{info=StoryInfo.load(this,affected);}catch(Exception missing){Diagnostics.failure("info.restore",missing);}}result=finished;}catch(Exception error){result="Không hoàn tất: "+error.getMessage();}final String end=result;final TocState.Entry entry=fresh;final List<VolumeGroup> prepared=groups;final StoryInfo story=info!=null?info:previousInfo;
      runOnUiThread(()->{if(token!=generation)return;libraryActionText=end;libraryActionUntil=SystemClock.elapsedRealtime()+15000;if(entry!=null){tocEntry=entry;tocGroups=prepared;if(detail&&story!=null)renderStoryInfo(story,entry.book);else if(section!=null&&!section.isEmpty()){VolumeGroup selected=null;for(VolumeGroup g:prepared)if(g.name.equals(section))selected=g;if(selected!=null){tocSection=selected.name;renderVolumeChapters(entry.book,selected,entry.chapters,entry.read,selected.readSummary);}else renderContents(entry.book,entry.chapters,prepared);}else renderContents(entry.book,entry.chapters,prepared);if(currentList!=null)currentList.setSelectionFromTop(first,offset);}else refreshLibraryView();showActionFeedback(end);});
    });}

  private void addLibraryLoadStatus(LinearLayout header){
    listLoadStatus=new TextView(this);
    // S4 1.0.4: no separate status line; feedback joins the page counter (showActionFeedback), load timing stays in the report.
    if(DeviceProfile.eink(this)){status=listLoadStatus;return;}
    listLoadStatus.setText(android.os.SystemClock.elapsedRealtime()<libraryActionUntil?libraryActionText:Repository.busy.get()||Repository.pendingAll?Repository.status:
      readyLibrary==null?"Đang chuẩn bị dữ liệu cục bộ":"Thư viện sẵn · chuẩn bị "+readyLibrary.loadMillis+"ms");
    listLoadStatus.setTextSize(12f);listLoadStatus.setTextColor(MUTED);
    listLoadStatus.setTypeface(UI_REGULAR);listLoadStatus.setIncludeFontPadding(false);
    listLoadStatus.setSingleLine(true);listLoadStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
    listLoadStatus.setPadding(0,dp(2),0,dp(2));
    header.addView(listLoadStatus,new LinearLayout.LayoutParams(-1,libraryLineHeight(listLoadStatus)));
    status=listLoadStatus;

  }

  private Store store;
  private android.content.SharedPreferences prefs;
  private LinearLayout root, bar, topBar, boundaryPrompt; private int boundaryDir = 0; private boolean pendingOpenAtEnd = false;
  public static final java.util.TimeZone VN_TZ = java.util.TimeZone.getTimeZone("Asia/Ho_Chi_Minh");
  public static String formatVnDate(long timeMs, String pattern) {
    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat(pattern, java.util.Locale.ROOT);
    sdf.setTimeZone(VN_TZ);
    return sdf.format(new java.util.Date(timeMs));
  }
  private static boolean isSyncingShelf = false;
  private int libraryListMode=0;
  private boolean reportExportPending=false;
  private TextView status, title, syncBadge;
  private Dialog settingsDialog,bookMenuDialog;
  private NativeReader nativeReader;
  private ListView currentList;
  private ScrollView currentScroll;
  private final java.util.ArrayDeque<Runnable> navStack = new java.util.ArrayDeque<>();
  private String visitSession="";
  private boolean readerReady = false;
  private boolean volumeUpPressed = false;
  private long volumeUpPressTime = 0;

  private void toggleTouchLock() {
    touchLocked=!touchLocked;
    prefs.edit().putBoolean("touch_lock",touchLocked).apply();
    if(nativeReader!=null)nativeReader.setTouchLocked(touchLocked);
    hideToolbar(); hideBoundaryPrompt();
    Repository.pocketPaused=touchLocked;Diagnostics.resumeMonitoring();
  }
  private volatile String bookId = "", chapterId = "";
  private int generation = 0;
  private final ExecutorService io = Executors.newSingleThreadExecutor();
  private BroadcastReceiver updates;
  private volatile int lastPos = 0;
  private volatile float lastFraction = 0;
  private static final Typeface UI_REGULAR=Typeface.create("sans-serif",Typeface.NORMAL);
  private static final Typeface UI_MEDIUM=Typeface.create(UI_REGULAR,500,false);
  private final int INK = Color.rgb(25, 25, 25), MUTED = Color.rgb(80, 80, 80);

  public void onCreate(Bundle state) {
    super.onCreate(state); java.util.TimeZone.setDefault(VN_TZ);
    final long boot=Diagnostics.now();Diagnostics.start(this);io.execute(()->ReportJob.installBundled(this));
    readyLibrary=LibraryState.peek();
    store = Store.get(this);
    prefs = getSharedPreferences("settings", 0);
    if(!prefs.getBoolean("auto_wifi_v6",false))prefs.edit().putBoolean("charging",true).putBoolean("auto_wifi_v6",true).commit();
    touchLocked=prefs.getBoolean("touch_lock",false);
    if(!prefs.getBoolean("migrated_font_v3",false)){prefs.edit().putInt("font2",2).putBoolean("migrated_font_v3",true).apply();}
    updates =
        new BroadcastReceiver() {
          public void onReceive(Context c, Intent i) {
            if(i.hasExtra("diagnostic_status")){if(Diagnostics.foreground)Toast.makeText(MainActivity.this,i.getStringExtra("diagnostic_status"),Toast.LENGTH_LONG).show();return;}
            if(i.getBooleanExtra("position_sync",false)&&homeSyncState!=null)homeSyncState.setText(ServerBridge.visibleStatus(c));
            String text = i.getStringExtra("text");
            if(DeviceProfile.images(MainActivity.this)&&nativeReader!=null&&chapterId.equals(i.getStringExtra("server_images_changed"))){nativeReader.setNotice("Ảnh đã tải · Mở lại chương để xem bản đầy đủ");return;}
            if(i.hasExtra("read_sync_book")){if(text!=null&&bookId.equals(i.getStringExtra("read_sync_book")))showActionFeedback(text);return;}
            if(i.getBooleanExtra("reading_position",false)){readyLibrary=LibraryState.peek();if(chapterId.isEmpty())refreshLibraryView();}
            if(i.getBooleanExtra("snapshot_changed",false)){readyLibrary=LibraryState.peek();refreshLibraryView();if(nativeReader!=null&&readyLibrary!=null){Store.Book b=displayBook(bookId);if(b!=null&&chapterId.equals(b.current)){int remaining=readyLibrary.summary(b).unread;if(remaining>=0)nativeReader.setRemainingChapters(remaining);}}}
            else if(i.getBooleanExtra("shelf_changed",false)||(i.getBooleanExtra("books_changed",false)&&LibraryState.hasDirty()))reloadLibrary(true,()->refreshLibraryView());
            else if(i.getBooleanExtra("books_changed",false)){readyLibrary=LibraryState.peek();refreshLibraryView();}
            if (text!=null&&status != null&&!storyInformation&&SystemClock.elapsedRealtime()>=libraryActionUntil){String shown=Repository.isSyncing?text:"";if(!String.valueOf(status.getText()).equals(shown))status.setText(shown);}
            if(i.getBooleanExtra("books_changed",false)&&!bookId.isEmpty()&&chapterId.isEmpty()&&currentList!=null&&currentList.getAdapter() instanceof BaseAdapter)((BaseAdapter)currentList.getAdapter()).notifyDataSetChanged();
            if (syncBadge != null) {
              syncBadge.setVisibility(Repository.isSyncing?View.VISIBLE:View.GONE);
              syncBadge.setText(Repository.isSyncing ? ("⤓ " + Repository.syncPct + "%") : (Repository.syncPct >= 100 ? "✓ Xong" : ""));
            }
            if (nativeReader != null) {
              nativeReader.setSyncStatus(Repository.isSyncing, Repository.syncPct);
            }
          }
        };
    if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(updates,new IntentFilter(Repository.EVENT),android.content.Context.RECEIVER_NOT_EXPORTED);else registerReceiver(updates, new IntentFilter(Repository.EVENT));
    ChargeJob.schedule(this, prefs.getBoolean("charging", true));
    io.execute(()->ReadSync.kick(this,"startup"));
    powerReceiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){ChargeJob.kick(c);}};
    registerReceiver(powerReceiver,new IntentFilter(Intent.ACTION_POWER_CONNECTED));
    networkCallback=new android.net.ConnectivityManager.NetworkCallback(){private boolean validated;public void onCapabilitiesChanged(android.net.Network n,android.net.NetworkCapabilities caps){boolean now=caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);if(now&&!validated){ReadSync.kick(MainActivity.this,"network_validated");ServerBridge.kick(MainActivity.this);}validated=now;}public void onLost(android.net.Network n){validated=false;}public void onAvailable(android.net.Network n){ReadSync.kick(MainActivity.this,"network_available");if(ChargeJob.isCharging(MainActivity.this))ChargeJob.kick(MainActivity.this);}};
    getSystemService(android.net.ConnectivityManager.class).registerDefaultNetworkCallback(networkCallback);
    HakoParser.ORIGIN=prefs.getString("origin","https://docln.sbs");
    Repository.init(this);GeckoClient.init(this);
    // Do not scan the library on the main thread before the home screen appears.
    // Use the persisted display state; validate only the selected content on its worker.
    Repository.syncPct=prefs.getInt("last_download_percent_v2",0);
    library();
    if(readyLibrary!=null){final UiLibrarySnapshot saved=readyLibrary;libraryIo.execute(saved::prepareIndices);}
    root.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){public boolean onPreDraw(){root.getViewTreeObserver().removeOnPreDrawListener(this);Diagnostics.elapsed("startup.first_layout",boot);return true;}});
  }

  /** Package-private for FixtureJourneyTest: how many times the shade was closed while locked. */
  int shadeCollapses;
  /** Page turns since the last automatic S4 refresh; package-private for FixtureJourneyTest. */
  int refreshTurns;
  /** S4: every eink_refresh_pages page turns (default 10, 0 = off) clear ghosting with one flash. */
  void pageTurned(){if(!DeviceProfile.eink(this))return;int every=prefs.getInt("eink_refresh_pages",10);if(every<=0){refreshTurns=0;return;}if(++refreshTurns>=every){refreshTurns=0;EinkStyle.flash(this);}}
  /** S4: time, battery and refresh go into the header row right after its title; nothing on the phone. */
  private void addDeviceStatus(LinearLayout header){addDeviceStatus(header,true);}
  private void addDeviceStatus(LinearLayout header,boolean withText){View cell=EinkStyle.statusCell(this,()->EinkStyle.flash(this),withText);if(cell==null)return;int at=header.getChildCount();for(int n=0;n<header.getChildCount();n++){ViewGroup.LayoutParams lp=header.getChildAt(n).getLayoutParams();if(lp instanceof LinearLayout.LayoutParams&&((LinearLayout.LayoutParams)lp).weight>0){at=n+1;break;}}header.addView(cell,at,new LinearLayout.LayoutParams(-2,-2));}
  private int dp(int x) {
    return (int) (getResources().getDisplayMetrics().density * x + .5f);
  }

  private int dp(float x) {
    return (int) (getResources().getDisplayMetrics().density * x + .5f);
  }

  private TextView text(String value, int size) {
    TextView t = new TextView(this);
    t.setText(value);
    if(size==18&&value.length()<60)t.setTag("keep_next");
    t.setTextColor(INK);
    t.setTextSize(size<=12?size+1:size);
    t.setTypeface(UI_REGULAR);
    t.setPadding(dp(12), dp(8), dp(12), dp(8));
    return t;
  }

  private Button button(String label, Runnable r) {
    Button b = new Button(this);
    b.setText(label);
    b.setTextColor(Color.BLACK);
    b.setTextSize(15f);
    b.setTypeface(UI_MEDIUM);
    b.setAllCaps(false);
    b.setSingleLine(false);
    b.setMaxLines(Integer.MAX_VALUE);
    b.setMinHeight(dp(48));
    b.setMinimumWidth(dp(48));
    b.setPadding(dp(12), dp(6), dp(12), dp(6));
    android.graphics.drawable.GradientDrawable btnBg = new android.graphics.drawable.GradientDrawable();
    btnBg.setColor(Color.WHITE);
    btnBg.setStroke(dp(1), DeviceProfile.eink(MainActivity.this)?Color.BLACK:Color.rgb(220,225,228));
    btnBg.setCornerRadius(dp(DeviceProfile.eink(this)?6:12));
    if(DeviceProfile.eink(this)){int g=EinkStyle.frameGap(this);b.setBackground(new android.graphics.drawable.InsetDrawable(btnBg,g,g,g,g));b.setPadding(dp(12),dp(6),dp(12),dp(6));}else b.setBackground(btnBg);
    b.setStateListAnimator(null);
    b.setOnClickListener(v -> r.run());
    return b;
  }

  private void row(String[] labels, Runnable[] actions) {
    LinearLayout l = new LinearLayout(this);
    for (int n = 0; n < labels.length; n++)
      l.addView(button(labels[n], actions[n]), new LinearLayout.LayoutParams(0, dp(46), 1));
    root.addView(l);
  }

  private StoryInfo currentStoryInfo;private boolean storyInformation;
  private void reset() {if(libraryActionUntil==Long.MAX_VALUE){libraryActionUntil=0;libraryActionText="";}storyInformation=false;currentStoryInfo=null;
    generation++;
    caughtUpPrompt=false; caughtUpBook=null;
    cancelLockKey();
    homeBookTitle=null;homeBookHint=null;homeSummary=null;homeSyncState=null;homeSourceBadge=null;
    currentList=null; currentScroll=null; status=null;listLoadStatus=null;libraryMetadata=null;libraryCounter=null;counterList=null;counterNote="";activeLibraryAdapter=null;activeLibraryBooks=null;libraryListMode=0;
    nativeReader=null;ServerBridge.activeBook="";
    readerReady = false;
    topBar = null; bar = null; boundaryPrompt = null; boundaryDir = 0; syncBadge = null;
    root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setFocusableInTouchMode(true);
    root.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
    root.setBackgroundColor(Color.WHITE);
    FrameLayout shell=new FrameLayout(this);
    shell.addView(root,new FrameLayout.LayoutParams(-1,-1));
    setContentView(shell);
    EinkStyle.watch(getWindow().getDecorView());EinkStyle.immersive(getWindow());
    root.requestFocus();
  }

  private void message(String s) {
    if (isFinishing()) return;
    new ReaderDialogBuilder(this)
        .setTitle("Hako Pocket")
        .setMessage(s)
        .setPositiveButton("Đóng", null)
        .show();
  }

  private void status() {
    if(storyInformation&&status!=null){if(SystemClock.elapsedRealtime()<libraryActionUntil&&!libraryActionText.isEmpty())status.setText(libraryActionText);return;}
    LinearLayout bottomBar = new LinearLayout(this);
    bottomBar.setOrientation(LinearLayout.HORIZONTAL);
    bottomBar.setGravity(Gravity.CENTER_VERTICAL);
    bottomBar.setPadding(dp(12), dp(4), dp(12), dp(4));

    status = text(SystemClock.elapsedRealtime()<libraryActionUntil&&!libraryActionText.isEmpty()?libraryActionText:(Repository.isSyncing?Repository.status:""), 11);
    status.setTextColor(MUTED);
    status.setMaxLines(1);
    status.setPadding(0, 0, 0, 0);
    bottomBar.addView(status, new LinearLayout.LayoutParams(0, -2, 1f));

    syncBadge = new TextView(this);
    syncBadge.setText(Repository.isSyncing ? ("⤓ " + Repository.syncPct + "%") : (Repository.syncPct >= 100 ? "✓ Xong" : ""));
    syncBadge.setTextSize(13);
    syncBadge.setTypeface(UI_MEDIUM);
    syncBadge.setTextColor(Color.BLACK);
    android.graphics.drawable.GradientDrawable pillBg = new android.graphics.drawable.GradientDrawable();
    pillBg.setColor(Color.WHITE);
    pillBg.setStroke(dp(1), Color.BLACK);
    pillBg.setCornerRadius(dp(4));
    syncBadge.setBackground(pillBg);
    syncBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
    syncBadge.setVisibility(Repository.isSyncing?View.VISIBLE:View.GONE);
    bottomBar.addView(syncBadge, new LinearLayout.LayoutParams(-2, -2));

    root.addView(bottomBar);
    // S4: the strip takes room only while it has something to say.
    if(DeviceProfile.eink(this)){bottomBar.setTag("status_bar");final TextView words=status,badge=syncBadge;Runnable fit=()->{boolean show=words.getText().length()>0||(badge.getVisibility()==View.VISIBLE&&badge.getText().length()>0);int want=show?View.VISIBLE:View.GONE;if(bottomBar.getVisibility()!=want)bottomBar.setVisibility(want);};
      android.text.TextWatcher watch=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence c,int a,int b,int d){}public void onTextChanged(CharSequence c,int a,int b,int d){}public void afterTextChanged(android.text.Editable e){fit.run();}};
      words.addTextChangedListener(watch);badge.addTextChangedListener(watch);fit.run();}
  }

  private final java.util.concurrent.ExecutorService webIo=java.util.concurrent.Executors.newSingleThreadExecutor(),readerIo=java.util.concurrent.Executors.newSingleThreadExecutor(),transferIo=java.util.concurrent.Executors.newSingleThreadExecutor();
  private void task(String label,Callable<?> work,Runnable done){taskOp(OperationTrace.classify(label),label,work,done);}
  private void taskOp(String code,String label,Callable<?> work,Runnable done){
    int token=generation;long queued=Diagnostics.now();OperationTrace.Span parent=OperationTrace.current();if(status!=null)status.setText(label);
    java.util.concurrent.ExecutorService executor=code.startsWith("data.")?transferIo:code.equals("read.open")?readerIo:OperationTrace.web(code)?webIo:io;
    executor.execute(()->{OperationTrace.Span span=OperationTrace.begin(code,queued,parent);try{
      if(token!=generation&&(code.equals("read.open")||code.startsWith("toc.")||code.equals("web.list")||code.equals("book.info"))){OperationTrace.end(span,"obsolete",0);return;}
      Diagnostics.elapsed("worker.wait",queued);long begun=Diagnostics.now();work.call();Diagnostics.elapsed("worker.run",begun);OperationTrace.workDone(span);
      runOnUiThread(()->{if(isFinishing()||isDestroyed()||token!=generation){OperationTrace.end(span,"obsolete",0);return;}long render=Diagnostics.now();OperationTrace.Span previous=OperationTrace.bind(span);String outcome="ok";try{if(done!=null)done.run();}catch(RuntimeException error){outcome="ui_error";throw error;}finally{Diagnostics.elapsed("ui.callback",render);OperationTrace.end(span,outcome,Diagnostics.now()-render);OperationTrace.restore(previous);}});
    }catch(Exception error){OperationTrace.end(span,error.getClass().getSimpleName(),0);Diagnostics.failure("worker",error);runOnUiThread(()->{if(isFinishing()||isDestroyed()||token!=generation)return;if(code.equals("book.info")&&currentStoryInfo!=null){showActionFeedback("Thông tin đã lưu · Chưa nhận được bản cập nhật");return;}if(status!=null)status.setText("Chưa hoàn tất");message(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());});}});
  }

  private void leaveReader(){if(nativeReader!=null)nativeReader.checkpoint();flushReaderSave();visitSession="";String old=Repository.activeBook;Repository.activeBook="";}
  private void exitApp(){isSyncingShelf=false;saveThen(()->{leaveReader();Repository.cancel.set(true);stopService(new Intent(this,DownloadService.class));finishAndRemoveTask();});}
  private void continueLatest(){final String fallback=prefs.getString("lastBook","");final String[] selected={fallback};task("Đang nhận vị trí đọc mới nhất…",()->{selected[0]=ServerBridge.resumeLatest(this,fallback);return null;},()->{navStack.push(this::library);if(selected[0].isEmpty()){bookList(false);return;}openChapter(selected[0],"");});}
  private void library() {
    navStack.clear();
    leaveReader();reset();bookId="";chapterId="";
    reloadLibrary(false,null);
    LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
    boolean einkHome=DeviceProfile.eink(this);TextView appName=text("HAKO POCKET",einkHome?18:20);if(einkHome)appName.setSingleLine(true);heading.addView(appName,new LinearLayout.LayoutParams(0,-2,1));
    Button report=button("Báo cáo",this::reportDialog);report.setTextSize(einkHome?14:13);report.setPadding(dp(4),0,dp(4),0);report.setContentDescription("Gửi báo cáo");heading.addView(report,new LinearLayout.LayoutParams(dp(einkHome?72:82),dp(48)));addDeviceStatus(heading,false);root.addView(heading);
    Button sourceBadge=button(sourceLabel(),this::connectionSettings);homeSourceBadge=sourceBadge;sourceBadge.setTextSize(12);sourceBadge.setSingleLine(true);sourceBadge.setEllipsize(android.text.TextUtils.TruncateAt.END);if(einkHome){LinearLayout sourceRow=new LinearLayout(this);sourceRow.setGravity(Gravity.CENTER_VERTICAL);sourceRow.addView(sourceBadge,new LinearLayout.LayoutParams(0,dp(48),1));sourceRow.addView(EinkStyle.statusText(this),new LinearLayout.LayoutParams(-2,-2));root.addView(sourceRow,new LinearLayout.LayoutParams(-1,dp(48)));}else root.addView(sourceBadge,new LinearLayout.LayoutParams(-1,dp(48)));
    homeSyncState=text(ServerBridge.visibleStatus(this),12);
    // Reserve two measured lines, including font padding and the user's font scale.
    homeSyncState.setLines(2);
    homeSyncState.setEllipsize(android.text.TextUtils.TruncateAt.END);
    homeSyncState.setOnClickListener(v->ServerBridge.settings(this));
    root.addView(homeSyncState,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
    LinearLayout grid=new LinearLayout(this);
    grid.setOrientation(1);
    boolean paused=prefs.getBoolean("sync_paused",false);
    String[] names={
      "Đọc tiếp","Vừa đọc","Yêu thích",
      "Tủ sách","Mới cập nhật","Đã tải xong",
      "Cập nhật",paused?"Tiếp tục":"Tạm dừng","Tìm kiếm",
      "Tài khoản","Cài đặt","Thoát"
    };
    int[] iconKinds={12,7,9,1,24,17,8,paused?12:20,10,11,13,6};
    Runnable[] actions={
      this::continueLatest,
      ()->{navStack.push(this::library);bookList(false);},
      ()->{navStack.push(this::library);frequentList();},
      ()->{navStack.push(this::library);bookList(true);},
      ()->{navStack.push(this::library);onlineList("Mới cập nhật",HakoParser.ORIGIN+"/danh-sach?truyendich=1&sapxep=capnhat");},
      ()->{navStack.push(this::library);frequentList(true);},
      ()->startDownloads("",Repository.MODE_SYNC_PERSONAL),
      ()->{boolean resume=prefs.getBoolean("sync_paused",false);Repository.setSyncPaused(this,!resume);library();if(resume)io.execute(()->Repository.restorePausedRequests(this));},
      this::searchDialog,
      this::accountSettings,
      this::settings,
      this::exitApp
    };
    if(!DeviceProfile.eink(MainActivity.this)){
      names[4]="Khám phá";
      Store.Book recent=displayBook(prefs.getString("lastBook",""));
      LinearLayout hero=new LinearLayout(this);hero.setOrientation(1);hero.setPadding(dp(18),dp(18),dp(18),dp(18));android.graphics.drawable.GradientDrawable background=new android.graphics.drawable.GradientDrawable();background.setColor(Color.rgb(235,244,240));background.setCornerRadius(dp(14));hero.setBackground(background);
      TextView label=text("TIẾP TỤC ĐỌC",12);label.setTextColor(Color.rgb(42,94,73));hero.addView(label);
      TextView book=text(recent==null?"Chọn câu chuyện tiếp theo":recent.title,21);homeBookTitle=book;book.setMaxLines(3);book.setEllipsize(android.text.TextUtils.TruncateAt.END);hero.addView(book);
      homeBookHint=text(recent==null?"Mở thư viện hoặc khám phá truyện mới":"Chạm để trở lại vị trí đã lưu",14);hero.addView(homeBookHint);hero.setOnClickListener(v->actions[0].run());LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.setMargins(dp(10),dp(12),dp(10),dp(16));root.addView(hero,hp);
    }
    int[] homeOrder={0,1,2,3,4,5,6,7,8,9,10,11};
    int cols=3;
    for(int n=0;n<homeOrder.length;n+=cols){
      LinearLayout line=new LinearLayout(this);
      line.setOrientation(0);
      for(int k=n;k<n+cols&&k<homeOrder.length;k++){
        final int j=homeOrder[k]; final int x=j;
        LinearLayout cell=new LinearLayout(this);
        cell.setOrientation(1);cell.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable cellBg = new android.graphics.drawable.GradientDrawable();
        cellBg.setColor(Color.WHITE);
        cellBg.setStroke(dp(1), DeviceProfile.eink(MainActivity.this)?Color.BLACK:Color.rgb(220,225,228));
        cellBg.setCornerRadius(dp(8));
        cell.setBackground(cellBg);
        cell.setPadding(dp(2), dp(6), dp(2), dp(6));cell.setMinimumHeight(dp(84));

        IconButton icon=new IconButton(this,iconKinds[j],names[j],false,actions[j]);icon.setBackgroundColor(Color.TRANSPARENT);
        cell.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));
        TextView label=new TextView(this);
        label.setText(names[j]);
        label.setTextSize(16f);label.setMaxLines(Integer.MAX_VALUE);label.setEllipsize(null);
        label.setTextColor(Color.BLACK);
        label.setTypeface(UI_MEDIUM);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0,dp(2),0,0);
        cell.addView(label);
        cell.setOnClickListener(v->actions[x].run());
        LinearLayout.LayoutParams lpCell = new LinearLayout.LayoutParams(0,-1,1f);
        lpCell.setMargins(dp(3),dp(3),dp(3),dp(3));
        line.addView(cell,lpCell);
      }
      float scale=getResources().getConfiguration().fontScale;int rowDp=DeviceProfile.eink(this)?(scale<=1.05f?84:(int)Math.ceil(60+40*scale)):104;line.setMinimumHeight(dp(rowDp));grid.addView(line,DeviceProfile.eink(this)?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(-1,-2));
    }
    // S4 at normal font size: four rows always fit, so the grid takes the whole free height (a scroll frame would leave a blank strip).
    if(DeviceProfile.eink(this)&&getResources().getConfiguration().fontScale<=1.05f){currentScroll=null;root.addView(grid,new LinearLayout.LayoutParams(-1,0,1f));}
    else{ScrollView homeScroll=profileScroll();homeScroll.setFillViewport(DeviceProfile.eink(this));homeScroll.addView(grid);currentScroll=homeScroll;root.addView(homeScroll,new LinearLayout.LayoutParams(-1,0,1f));}
    Store.Book last=displayBook(prefs.getString("lastBook",""));
    TextView summary=text(last==null?"Chọn truyện để đọc · Đồng bộ trước khi tắt Wi-Fi":"Đọc tiếp: "+last.title,15);homeSummary=summary;summary.setVisibility(View.GONE);summary.setMaxLines(2);summary.setEllipsize(android.text.TextUtils.TruncateAt.END);root.addView(summary,new LinearLayout.LayoutParams(-1,-2));
    status();
  }
    private void onlineListDirect(String title, String url) {
    leaveReader();reset();bookId="";chapterId="";
    String[] categories={"Truyện Dịch","Convert","Sáng Tác","Mới Đăng","Hoàn Thành"};
    String[] queries={"truyendich=1&sapxep=capnhat","convert=1&sapxep=capnhat",
        "sangtac=1&sapxep=capnhat","truyendich=1&sapxep=truyenmoi",
        "hoanthanh=1&sapxep=capnhat"};
    LinearLayout header=new LinearLayout(this);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(new IconButton(this,4,"Quay lại",this::goBack),new LinearLayout.LayoutParams(dp(48),dp(48)));
    TextView heading=new TextView(this);
    heading.setText(title); heading.setTextSize(16); heading.setTypeface(UI_MEDIUM);
    heading.setTextColor(INK); heading.setSingleLine(true);
    heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
    heading.setOnLongClickListener(v->{message(title);return true;});
    header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));

    header.addView(new IconButton(this,13,"Bộ lọc",()->new ReaderDialogBuilder(this)
        .setTitle("Chọn danh sách").setItems(categories,(d,index)->onlineList(categories[index],
          HakoParser.ORIGIN+"/danh-sach?"+queries[index])).setNegativeButton("Đóng",null).show()),
        new LinearLayout.LayoutParams(dp(48),dp(48)));
    header.addView(new IconButton(this,14,"Mở web",()->browse(url)),new LinearLayout.LayoutParams(dp(48),dp(48)));
    addDeviceStatus(header);root.addView(header);
    android.net.Uri sourceUri=android.net.Uri.parse(url);
    LinearLayout discovery=new LinearLayout(this);
    String[] labels={"Cập nhật","Truyện mới","Hoàn thành"};String[] sorts={"truyendich=1&sapxep=capnhat","truyendich=1&sapxep=truyenmoi","hoanthanh=1&sapxep=capnhat"};
    for(int n=0;n<labels.length;n++){final int selected=n;Button tab=button(labels[n],()->onlineList(labels[selected],HakoParser.ORIGIN+"/danh-sach?"+sorts[selected]));tab.setTextSize(DeviceProfile.eink(MainActivity.this)?13:15);discovery.addView(tab,new LinearLayout.LayoutParams(0,dp(48),1));}root.addView(discovery);

    final PagedBookList list = new PagedBookList(this);
    currentList = list;
    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    int parsedPage=1;try{parsedPage=Math.max(1,Integer.parseInt(sourceUri.getQueryParameter("page")));}catch(Exception ignored){}final int sourcePage=parsedPage;
    LinearLayout paging=new LinearLayout(this);Button previous=button("← Trang trước",()->onlineList(title,sourcePageUrl(url,sourcePage-1)));previous.setEnabled(sourcePage>1);Button next=button("Trang sau →",()->onlineList(title,sourcePageUrl(url,sourcePage+1)));next.setEnabled(false);paging.addView(previous,new LinearLayout.LayoutParams(0,dp(48),1));TextView pageLabel=new TextView(this);pageLabel.setText(" "+sourcePage+" ");pageLabel.setGravity(Gravity.CENTER);paging.addView(pageLabel,new LinearLayout.LayoutParams(-2,dp(48)));paging.addView(next,new LinearLayout.LayoutParams(0,dp(48),1));root.addView(paging);

    status();
    final List<HakoParser.Link> stories = new ArrayList<>();
    task("Đang tải danh sách…", () -> {
      if(ServerSource.available(this)){try{stories.addAll(ServerSource.discover(this,url));return null;}catch(Exception e){ServerSource.failed(this,e);}}
      String html = Repository.page(url, false);
      stories.addAll(HakoParser.storyList(html, url));
      return null;
    }, () -> {
      next.setEnabled(!stories.isEmpty());
      if (stories.isEmpty()) {
        status.setText("Không có truyện ở trang này. Thử từ khóa khác hoặc quay về trang trước.");
        return;
      }


      list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
      list.setDrawSelectorOnTop(false);
      list.setDivider(null);
      list.setDividerHeight(dp(5));
      list.setPadding(dp(6),dp(3),dp(6),dp(3));
      list.setClipToPadding(true);
      list.setAdapter(new ArrayAdapter<HakoParser.Link>(this, 0, stories) {
        public View getView(int p, View convert, ViewGroup parent) {
          HakoParser.Link item = getItem(p);
          LinearLayout card = new LinearLayout(MainActivity.this);
          card.setOrientation(LinearLayout.VERTICAL);
          card.setGravity(Gravity.TOP);
          card.setLayoutParams(new AbsListView.LayoutParams(-1, list.rowHeight(p)));
          card.setMinimumHeight(dp(52));

          android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
          cardBg.setColor(Color.WHITE);
          cardBg.setStroke(dp(1), DeviceProfile.eink(MainActivity.this)?Color.BLACK:Color.rgb(220,225,228));
          cardBg.setCornerRadius(dp(6));
          card.setBackground(cardBg);
          card.setPadding(dp(10), dp(2), dp(10), dp(2));

          TextView titleView = new TextView(MainActivity.this);
          titleView.setText(item.title);
          titleView.setTextSize(DeviceProfile.eink(MainActivity.this)?16f:17f);
          titleView.setTypeface(UI_MEDIUM);
          titleView.setTextColor(Color.BLACK);
          titleView.setMaxLines(Integer.MAX_VALUE);
          titleView.setEllipsize(null);
          card.addView(titleView);
          boolean framed=DeviceProfile.eink(MainActivity.this);

          if (framed || !item.info.isEmpty()) {
            TextView infoView = new TextView(MainActivity.this);
            infoView.setText(item.info);
            infoView.setTextSize(13f);
            infoView.setTextColor(MUTED);
            infoView.setMaxLines(1);
            infoView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            infoView.setPadding(0, dp(2), 0, 0);
            card.addView(infoView);
          }
          if(framed){EinkStyle.applyTree(card);BookUi.lines(titleView,2);if(card.getChildCount()>1)BookUi.lines((TextView)card.getChildAt(1),1);}
          return card;
        }
      });
      status.setText(stories.size()+" truyện");
      list.setOnItemLongClickListener((a,v,p,id)->{
        HakoParser.Link item=stories.get(p);
        message(item.title+(item.info.isEmpty()?"":"\n\n"+item.info));return true;
      });
      list.setOnItemClickListener((a, v, p, id) -> {
        navStack.push(() -> onlineList(title, url));
        openStoryInfo(stories.get(p),false);
      });

    });
  }

  private String sourcePageUrl(String url,int page){android.net.Uri uri=android.net.Uri.parse(url);android.net.Uri.Builder builder=uri.buildUpon().clearQuery();for(String key:uri.getQueryParameterNames())if(!key.equals("page"))for(String value:uri.getQueryParameters(key))builder.appendQueryParameter(key,value);return builder.appendQueryParameter("page",String.valueOf(Math.max(1,page))).build().toString();}
  private void searchStories(String query){String q=query.trim();if(q.isEmpty())return;prefs.edit().putString("last_search",q).apply();try{String u=HakoParser.ORIGIN+"/tim-kiem?keywords="+java.net.URLEncoder.encode(q,"UTF-8");onlineList("Tìm: "+q,u);}catch(Exception ignored){}}
  private void searchDialog() {
    EditText field=new EditText(this);field.setSingleLine(true);field.setHint("Nhập tên truyện hoặc tác giả…");field.setText(prefs.getString("last_search",""));field.selectAll();
    new ReaderDialogBuilder(this).setTitle("Tìm kiếm HAKO").setView(field).setPositiveButton("Tìm",(d,w)->{navStack.push(this::library);searchStories(field.getText().toString());}).setNegativeButton("Hủy",null).show();
  }

  private void bookList(boolean shelf){openLibraryList(shelf?1:4);if(shelf&&ServerSource.preferred(this)){final int token=generation;preparedIo.execute(()->{try{ServerSource.shelf(this,false);UiLibrarySnapshot saved=LibraryState.peek();runOnUiThread(()->{readyLibrary=saved;if(token==generation)refreshLibraryView();});}catch(Exception e){runOnUiThread(()->{if(token==generation)showActionFeedback("Tủ sách đã lưu · Server chưa trả dữ liệu mới");});}});}}
  private void renderBookList(boolean shelf){
    leaveReader();reset();bookId="";chapterId="";libraryListMode=shelf?1:4;
    LinearLayout topBar = new LinearLayout(this);
    topBar.setOrientation(LinearLayout.VERTICAL);
    topBar.setPadding(dp(10), dp(3), dp(10), dp(2));

    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);

    TextView headerTitle = new TextView(this);
    headerTitle.setText(shelf ? "Tủ sách" : "Vừa đọc");
    headerTitle.setTextSize(18f);
    headerTitle.setTypeface(UI_MEDIUM);
    headerTitle.setTextColor(INK);
    headerTitle.setSingleLine(true);
    header.addView(headerTitle, new LinearLayout.LayoutParams(0, -2, 1f));

    header.addView(new IconButton(this,0,"Trang chính",this::library), new LinearLayout.LayoutParams(dp(48), dp(48)));

    final TextView syncStatus = new TextView(this);
    IconButton btnSync = new IconButton(this,shelf?8:7,shelf?"Cập nhật":"Lịch sử",()->{
      if(shelf){Repository.cancel.set(false);syncStatus.setText("Đang cập nhật nền · vẫn dùng danh sách đã lưu");if(libraryCounter!=null){counterNote="Đang cập nhật nền";updateCounter();}startDownloads("",Repository.MODE_SYNC_LIBRARY);}
      else browse(HakoParser.ORIGIN+"/lich-su-doc");
    });
    LinearLayout.LayoutParams lpSync = new LinearLayout.LayoutParams(dp(48), dp(48));
    lpSync.setMargins(dp(4), 0, 0, 0);
    header.addView(btnSync, lpSync);

    Button btnMore = button("⋯", () -> {
      new ReaderDialogBuilder(this).setItems(shelf?new String[]{
        "Dừng tải", "HAKO / Tủ sách",
        prefs.getBoolean("unreadOnly", false) ? "Hiện tất cả truyện" : "Chỉ bộ còn chương mới",
        "Thêm link truyện (dán URL)"
      }:new String[]{"Dừng tải","HAKO / Lịch sử","Thêm link truyện (dán URL)"}, (d, w) -> {
        if(!shelf){if(w==0)stopDownloads();if(w==1)browse(HakoParser.ORIGIN+"/lich-su-doc");if(w==2)addDialog();return;}
        if (w == 0) stopDownloads();
        if (w == 1) browse(HakoParser.ORIGIN + "/ke-sach");
        if (w == 2) {
          prefs.edit().putBoolean("unreadOnly", !prefs.getBoolean("unreadOnly", false)).apply();
          bookList(true);
        }
        if (w == 3) addDialog();
      }).show();
    });
    LinearLayout.LayoutParams lpMore = new LinearLayout.LayoutParams(-2, dp(30));
    lpMore.setMargins(dp(4), 0, 0, 0);
    header.addView(btnMore, lpMore);
    addDeviceStatus(header,false);topBar.addView(header);

    syncStatus.setText(libraryMetadataText(libraryListMode,libraryBooks(libraryListMode).size()));
    libraryMetadata=syncStatus;
    syncStatus.setTextSize(13f);
    syncStatus.setTextColor(MUTED);
    syncStatus.setSingleLine(true);
    syncStatus.setPadding(0, dp(1), 0, 0);
    if(!DeviceProfile.eink(this))topBar.addView(syncStatus,new LinearLayout.LayoutParams(-1,libraryLineHeight(syncStatus)));
    // Both metadata lines reserve their height before any data arrives.

    addLibraryLoadStatus(topBar);
    root.addView(topBar);

    List<Store.Book> books = libraryBooks(libraryListMode);
    activeLibraryBooks=books;

    PagedBookList list = new PagedBookList(this);
    list.cardsWithControls(!shelf);
    currentList = list;
    list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    list.setDrawSelectorOnTop(false);
    list.setDivider(null);
    list.setDividerHeight(dp(3));
    list.setPadding(dp(6), dp(6), dp(6), dp(4));
    list.setClipToPadding(true);



    activeLibraryAdapter=new ArrayAdapter<Store.Book>(this, 0, books) {
      public View getView(int p, View convert, ViewGroup parent) {
        Store.Book b = getItem(p);
        LinearLayout card = new LinearLayout(MainActivity.this);
        card.setOrientation(LinearLayout.VERTICAL);
        // A focusable download child suppresses ListView's item click. Own the
        // card action explicitly; the download child keeps its separate click.
        card.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        card.setOnClickListener(v -> {
          pushCurrentScreenForMenu();
          openBook(b);
        });
        card.setOnLongClickListener(v -> {
          bookMenu(b);
          return true;
        });
        card.setGravity(Gravity.TOP);
        card.setLayoutParams(new AbsListView.LayoutParams(-1, list.rowHeight(p)));

        android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
        cardBg.setColor(Color.WHITE);
        cardBg.setStroke(dp(1), Color.BLACK);
        cardBg.setCornerRadius(dp(4));
        card.setBackground(cardBg);
        card.setPadding(dp(8), dp(2.5f), dp(8), dp(2.5f));

        LinearLayout top = new LinearLayout(MainActivity.this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleView = new TextView(MainActivity.this);
        titleView.setText(b.title);
        titleView.setTextSize(16f);
        titleView.setTypeface(UI_MEDIUM);
        titleView.setTextColor(Color.BLACK);
        titleView.setIncludeFontPadding(false);
        titleView.setMaxLines(Integer.MAX_VALUE);
        titleView.setEllipsize(null);
        top.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));

        UiLibrarySnapshot.Summary summary=readyLibrary.summary(b);
        int newCount = summary.newCount;
        boolean framed=DeviceProfile.eink(MainActivity.this);
        TextView badge=null;
        if (shelf && newCount > 0) {
          badge = new TextView(MainActivity.this);
          badge.setText("+" + newCount + " mới");
          badge.setTextSize(10f);
          badge.setTextColor(Color.WHITE);
          badge.setBackgroundColor(Color.BLACK);
          badge.setTypeface(UI_MEDIUM);
          badge.setPadding(dp(4), dp(1), dp(4), dp(1));
          LinearLayout.LayoutParams lpBadge = new LinearLayout.LayoutParams(-2, -2);
          lpBadge.setMargins(dp(5), 0, 0, 0);
          if(framed)badge.setIncludeFontPadding(false);else top.addView(badge, lpBadge);
        }
        card.addView(top);

        int unread=summary.remaining;

        TextView subView = new TextView(MainActivity.this);
        subView.setTextSize(13f);
        subView.setTextColor(MUTED);
        subView.setMaxLines(Integer.MAX_VALUE);
        subView.setEllipsize(null);
        subView.setPadding(0, dp(1), 0, 0);
        subView.setText((summary.missingImages>0?"Thiếu "+summary.missingImages+" ảnh · ":"")+summary.readLabel());
        if(shelf&&framed){
          // The new-chapter mark sits on the status line so the title keeps the full width.
          LinearLayout foot=new LinearLayout(MainActivity.this);foot.setGravity(Gravity.CENTER_VERTICAL);
          foot.addView(subView,new LinearLayout.LayoutParams(0,-2,1));
          if(badge!=null){LinearLayout.LayoutParams mark=new LinearLayout.LayoutParams(-2,-2);mark.setMargins(dp(6),0,0,0);foot.addView(badge,mark);}
          card.addView(foot);
        }
        else if(shelf)card.addView(subView);
        else {
          LinearLayout controls=new LinearLayout(MainActivity.this);controls.setGravity(Gravity.CENTER_VERTICAL);
          controls.addView(subView,new LinearLayout.LayoutParams(0,-2,1));
        if (!shelf) {
          controls.addView(new IconButton(MainActivity.this,18,"Tải toàn bộ: "+b.title,
              ()->startDownloads(b.id,Repository.MODE_BOOK_ALL)),
              new LinearLayout.LayoutParams(dp(48),dp(48)));
          controls.addView(new IconButton(MainActivity.this,store.isCompleted(b.id)?22:17,"Truyện đã kết thúc: "+b.title,()->libraryAction("Đã chọn trạng thái truyện · "+b.title,()->{store.setCompleted(b.id,!store.isCompleted(b.id));return null;},"Đã lưu trạng thái truyện")),new LinearLayout.LayoutParams(dp(48),dp(48)));
          controls.addView(new IconButton(MainActivity.this,23,"Xóa chương đã tải: "+b.title,()->libraryAction("Đã chọn xóa chương · "+b.title,()->{store.clearDownloaded(b.id);return null;},"Đã xóa chương · giữ thông tin và tiến trình")),new LinearLayout.LayoutParams(dp(48),dp(48)));
        }
          card.addView(controls);
        }

        // Style now rather than after the first layout, then pin the text heights.
        if(framed){if(shelf)card.setPadding(dp(8),dp(1),dp(8),dp(1));EinkStyle.applyTree(card);BookUi.lines(titleView,2);BookUi.lines(subView,shelf?1:2);}
        return card;
      }
    };
    list.setAdapter(activeLibraryAdapter);
    list.setOnItemClickListener((a, v, p, id) -> { pushCurrentScreenForMenu(); openBook(books.get(p)); });
    list.setOnItemLongClickListener((a, v, p, id) -> { bookMenu(books.get(p)); return true; });
    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    addLibraryPageCounter(list);

  }
  private void addLibraryPageCounter(PagedBookList list){if(!DeviceProfile.eink(this))return;TextView count=BookUi.text(this,"",EinkStyle.MIN_TEXT_SP,false);count.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);count.setPadding(dp(8),0,dp(4),0);count.setSingleLine(true);count.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout counterRow=new LinearLayout(this);counterRow.setGravity(Gravity.CENTER_VERTICAL);counterRow.addView(count,new LinearLayout.LayoutParams(0,-2,1));TextView clock=EinkStyle.statusText(this);clock.setPadding(dp(4),0,dp(10),0);counterRow.addView(clock,new LinearLayout.LayoutParams(-2,-2));root.addView(counterRow,new LinearLayout.LayoutParams(-1,dp(26)));libraryCounter=count;counterList=list;counterNote=SystemClock.elapsedRealtime()<libraryActionUntil&&!libraryActionText.isEmpty()?libraryActionText:"";list.onPageChanged(this::updateCounter);}
  private TextView libraryCounter;private PagedBookList counterList;private String counterNote="";
  /** S4 list footer: page range first, then any running action, in one fixed-height line. */
  private void updateCounter(){if(libraryCounter==null||counterList==null)return;String label=counterList.pageLabel()+(counterNote.isEmpty()?"":" · "+counterNote);if(!label.contentEquals(libraryCounter.getText()))libraryCounter.setText(label);}
  private boolean hasNew(Store.Book b){try{return Integer.parseInt(b.shelfInfo.split(" ")[0])>0;}catch(Exception e){return false;}}
  private void frequentList(){frequentList(false);}
  private void frequentList(boolean completedOnly){openLibraryList(completedOnly?3:2);}
  private void renderFrequentList(boolean completedOnly){
    leaveReader();reset();bookId="";chapterId="";libraryListMode=completedOnly?3:2;
    LinearLayout topBar = new LinearLayout(this);
    topBar.setOrientation(LinearLayout.VERTICAL);
    topBar.setPadding(dp(10), dp(3), dp(10), dp(2));

    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);

    TextView headerTitle = new TextView(this);
    headerTitle.setText(completedOnly?"Đã tải xong":"Yêu thích");
    headerTitle.setTextSize(18f);
    headerTitle.setTypeface(UI_MEDIUM);
    headerTitle.setTextColor(INK);
    headerTitle.setSingleLine(true);
    header.addView(headerTitle, new LinearLayout.LayoutParams(0, -2, 1f));

    header.addView(new IconButton(this,0,"Trang chính",this::library), new LinearLayout.LayoutParams(dp(48), dp(48)));
    addDeviceStatus(header,false);topBar.addView(header);

    List<Store.Book> books = libraryBooks(libraryListMode);
    activeLibraryBooks=books;

    TextView infoView = new TextView(this);
    infoView.setText((completedOnly?"Đã lưu tại máy này hoặc thiết bị khác · ":"Đọc nhiều trước · Truyện ghim để dễ tìm · ") + books.size() + " bộ");
    infoView.setTextSize(13f);
    infoView.setTextColor(MUTED);
    infoView.setSingleLine(true);
            infoView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    infoView.setPadding(0, dp(1), 0, 0);
    libraryMetadata=infoView;
    if(!DeviceProfile.eink(this))topBar.addView(infoView,new LinearLayout.LayoutParams(-1,libraryLineHeight(infoView)));

    addLibraryLoadStatus(topBar);
    root.addView(topBar);

    PagedBookList list = new PagedBookList(this);
    currentList = list;
    list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    list.setDrawSelectorOnTop(false);
    list.setDivider(null);
    list.setDividerHeight(dp(3));
    list.setPadding(dp(6), dp(6), dp(6), dp(4));
    list.setClipToPadding(true);



    activeLibraryAdapter=new ArrayAdapter<Store.Book>(this, 0, books) {
      public View getView(int p, View convert, ViewGroup parent) {
        Store.Book b = getItem(p);
        LinearLayout card = new LinearLayout(MainActivity.this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.TOP);
        card.setLayoutParams(new AbsListView.LayoutParams(-1, list.rowHeight(p)));

        android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
        cardBg.setColor(Color.WHITE);
        cardBg.setStroke(dp(1), Color.BLACK);
        cardBg.setCornerRadius(dp(4));
        card.setBackground(cardBg);
        card.setPadding(dp(8), dp(2.5f), dp(8), dp(2.5f));

        LinearLayout top = new LinearLayout(MainActivity.this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleView = new TextView(MainActivity.this);
        titleView.setText((b.pinned ? "★ " : store.isKeepFull(b.id) ? "↓ " : "") + b.title);
        titleView.setTextSize(16f);
        titleView.setTypeface(UI_MEDIUM);
        titleView.setTextColor(Color.BLACK);
        titleView.setIncludeFontPadding(false);
        titleView.setMaxLines(Integer.MAX_VALUE);
        titleView.setEllipsize(null);
        top.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));

        UiLibrarySnapshot.Summary summary=readyLibrary.summary(b);
        int totalChs=summary.total;
        boolean fullMode=summary.full;
        int newChsTotal=totalChs,newChsDownloaded=summary.stored;
        TextView badge = new TextView(MainActivity.this);
        badge.setTextSize(10f);
        badge.setTextColor(Color.WHITE);
        badge.setTypeface(UI_MEDIUM);
        badge.setPadding(dp(4), dp(1), dp(4), dp(1));
        LinearLayout.LayoutParams lpBadge = new LinearLayout.LayoutParams(-2, -2);
        lpBadge.setMargins(dp(5), 0, 0, 0);

        card.addView(top);

        StringBuilder sub = new StringBuilder();
        if (totalChs == 0) {
          sub.append("Chưa có mục lục · Cần bật Wi-Fi để cập nhật");
        } else if (newChsTotal == 0 || newChsDownloaded >= newChsTotal) {
          sub.append(fullMode?"Đã lưu đủ ":"Bắt kịp ").append(totalChs).append(" chương · Offline");
        } else {
          int unread = newChsTotal - newChsDownloaded;
          sub.append("Đã lưu ").append(newChsDownloaded).append("/").append(newChsTotal).append(fullMode?" chương":" ch tiếp theo").append(" · còn ").append(unread);
        }
        if (b.stamp > 0) {
          sub.append(" · ").append(formatVnDate(b.stamp, "dd/MM"));
        }

        TextView subView = new TextView(MainActivity.this);
        subView.setTextSize(13f);
        subView.setTextColor(MUTED);
        subView.setMaxLines(Integer.MAX_VALUE);
        subView.setEllipsize(null);
        subView.setPadding(0, dp(1), 0, 0);
        int storedAll=summary.stored;
        subView.setText((summary.missingImages>0?"Thiếu "+summary.missingImages+" ảnh · ":"")+"Máy này "+storedAll+"/"+totalChs+" chương"+(summary.newCount>0?" · "+summary.newCount+" mới":""));
        android.graphics.drawable.GradientDrawable badgeBg=new android.graphics.drawable.GradientDrawable();badgeBg.setColor(Color.BLACK);badgeBg.setCornerRadius(dp(5));badge.setBackground(badgeBg);badge.setPadding(dp(5),dp(2),dp(5),dp(2));badge.setText(totalChs==0?"Chưa rõ":summary.unread+" chưa đọc");badge.setTextSize(15f);
        LinearLayout meta=new LinearLayout(MainActivity.this);meta.setGravity(Gravity.CENTER_VERTICAL);boolean stack=!DeviceProfile.eink(MainActivity.this)&&getResources().getConfiguration().fontScale>1.25f;meta.setOrientation(stack?1:0);
        meta.addView(subView,stack?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams unreadBadge=new LinearLayout.LayoutParams(-2,-2);unreadBadge.setMargins(dp(6),0,0,0);
        meta.addView(badge,unreadBadge);card.addView(meta);
        if(DeviceProfile.eink(MainActivity.this)){EinkStyle.applyTree(card);BookUi.lines(titleView,2);BookUi.lines(subView,2);}

        return card;
      }
    };
    list.setAdapter(activeLibraryAdapter);
    list.setOnItemClickListener((a, v, i, id) -> { pushCurrentScreenForMenu(); openBookContents(books.get(i)); });
    list.setOnItemLongClickListener((a, v, i, id) -> { bookMenu(books.get(i)); return true; });
    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    addLibraryPageCounter(list);
  }
  private void saveBook(){final String bid=bookId;Repository.cancel.set(false);
    task("Đang lưu lên HAKO…",()->{Store.Book b=store.book(bid);if(b==null)throw new IOException("Không tìm thấy truyện");if(!b.followed){RenderedPage.action(this,b.url,"follow");store.followed(b.id,true,b.shelfRank);}ReadSync.kick(this,"follow_saved");return null;},()->{View follow=root.findViewWithTag("reader.follow");if(follow!=null)follow.setContentDescription("Đã lưu tủ sách");showActionFeedback("Đã lưu vào tủ sách HAKO");});
  }
  private boolean caughtUpPrompt=false;
  private volatile boolean caughtUpUpdating=false;
  private Store.Book caughtUpBook;

  private void markCaughtUp(Store.Book b){
    if(b!=null&&!caughtUpUpdating)submitCaughtUp(b);
  }

  private void submitCaughtUp(Store.Book b){if(!caughtUpUpdating)submitCaughtUpConfirmed(b,false);}
  private void submitCaughtUpConfirmed(Store.Book b,boolean acceptIllustrations){
    if(b==null||caughtUpUpdating)return;caughtUpUpdating=true;
    final String[] failure={""};
    task("Đang lưu đã đọc…",()->{try{if(store.unread(b.id)>0)throw new IOException("Chưa gửi Đọc hết lên HAKO · "+store.readCounts(store.chapters(b.id)).label());store.queueCaughtUp(b.id,acceptIllustrations);ReadSync.kick(this,"manual_caught_up");}catch(Exception e){failure[0]=e.getMessage();}finally{caughtUpUpdating=false;}return null;},()->{if(!failure[0].isEmpty()){message(failure[0]);return;}boolean queued=store.queued(b.id);if(nativeReader!=null)nativeReader.setNotice(queued?"Đã đọc · Chờ đồng bộ HAKO":"Đã đọc trên máy · Không chờ gửi HAKO");if(status!=null)status.setText(queued?"Đã lưu hàng chờ HAKO":"Không chờ gửi HAKO");});
  }

  private void stopDownloads(){Repository.stopDownloads(this);libraryActionText="Đã dừng tải theo yêu cầu";libraryActionUntil=SystemClock.elapsedRealtime()+15000;showActionFeedback(libraryActionText);}
  private void readerMenu(){String[] all={"Chương trước","Chương tiếp","Đánh dấu đoạn","Ẩn thanh công cụ","Tải trước / tiếp tục","Dừng tải","Mở HAKO","Chạm lật trang: "+(prefs.getBoolean("taps",true)?"Bật":"Tắt"),"Đầu chương","Cuối chương","Đã bắt kịp trên HAKO","Tải lại chương này","Tìm trong chương này","Chỉ tải lại ảnh thiếu"};String[] listed=DeviceProfile.images(this)?all:java.util.Arrays.copyOf(all,all.length-1);ReaderDialogBuilder menu=new ReaderDialogBuilder(this);menu.setItems(listed,(d,w)->{
    if(w==0)saveThen(()->adjacent(-1));if(w==1)saveThen(()->adjacent(1));if(w==2)bookmarks();if(w==3){hideToolbar();}if(w==4)startDownloads(bookId,Repository.MODE_BOOK_NEXT);if(w==5)stopDownloads();if(w==6){final String bid=bookId,cid=chapterId;final String[] url={""};task("Đang mở HAKO…",()->{Store.Chapter ch=store.chapter(bid,cid);if(ch!=null)url[0]=ch.url;return null;},()->{if(!url[0].isEmpty())browse(url[0]);});}if(w==7){boolean t=!prefs.getBoolean("taps",true);prefs.edit().putBoolean("taps",t).apply();if(nativeReader!=null)nativeReader.taps(t);}if(w==8&&nativeReader!=null)nativeReader.jump(false);if(w==9&&nativeReader!=null)nativeReader.jump(true);if(w==10)markCaughtUp(displayBook(bookId));if(w==12){searchInChapter();}if(w==13){final String bid=bookId,cid=chapterId;task("Đang tải ảnh còn thiếu…",()->{Repository.cancel.set(false);Repository.downloadImages(this,store.chapter(bid,cid));return null;},()->showReader(bid,cid));}if(w==11){final String bid=bookId,cid=chapterId;task("Tải lại chương…",()->{Repository.cancel.set(false);Repository.download(this,store.chapter(bid,cid),true);return null;},()->showReader(bid,cid));}}).show();}
  private void confirmBulk() {
    EinkDialog.show(
        this,
        "Đồng bộ thư viện",
        "Tải phạm vi offline của các truyện đã có trong thư viện, kể cả khi không sạc. Bạn có thể dừng bất cứ lúc nào.",
        "Tải ngay",
        () -> startDownloads("", Repository.MODE_SYNC_LIBRARY),
        "Hủy",
        null);
  }

  private void startDownloads(String id, int mode) {OperationTrace.Span trace=OperationTrace.begin(mode==Repository.MODE_READER_NEXT?"download.prefetch":"download.enqueue");try{if(id!=null&&!id.isEmpty())store.allowDownloads(id);
    if(prefs.getBoolean("sync_paused",false)&&mode!=Repository.MODE_BOOK_ALL){if(mode!=Repository.MODE_READER_NEXT)showActionFeedback("Đang tạm dừng · Chọn Tiếp tục trên trang chính");return;}
    if(mode==Repository.MODE_BOOK_ALL && !id.isEmpty()) {
      if(nativeReader!=null&&id.equals(bookId)){flushReaderSave();nativeReader=null;ServerBridge.activeBook="";readerReady=false;contents(displayBook(id));}
      final java.util.concurrent.Future<?> savedBeforeReset=lastReaderSave;libraryAction("Đã chọn tải full · đặt lại chưa đọc",()->{if(savedBeforeReset!=null)savedBeforeReset.get();store.resetUnreadForFull(id);store.setKeepFull(id,true);Intent request=new Intent(this,DownloadService.class).putExtra("book",id).putExtra("mode",mode);startForegroundService(request);return null;},"Đã xếp hàng tải full · tất cả chương chưa đọc");return;
    }
    if(mode==Repository.MODE_SYNC_LIBRARY){Repository.notify(this,Repository.busy.get()?"Đã nhận Cập nhật · chờ tác vụ hiện tại kết thúc":"Đã nhận Cập nhật · chuẩn bị kết nối HAKO");libraryHandler.removeCallbacks(libraryClock);libraryHandler.postDelayed(libraryClock,1000);}
    Intent i = new Intent(this, DownloadService.class).putExtra("book", id).putExtra("mode", mode);
    startForegroundService(i);
  }finally{OperationTrace.end(trace,"complete",0);}}

  private Dialog fullScreenPanel(String titleText,View original,Runnable apply){final View content;if(original instanceof LinearLayout && !(original instanceof SettingsPages)){if(DeviceProfile.eink(this))content=new SettingsPages(this,(LinearLayout)original);else{ScrollView holder=profileScroll();holder.addView(original);content=holder;}}else content=original;Dialog panel=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setBackgroundColor(Color.WHITE);page.setPadding(dp(8),dp(6),dp(8),dp(6));LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.addView(new IconButton(this,4,"Quay lại",panel::dismiss),new LinearLayout.LayoutParams(dp(48),dp(48)));TextView heading=text(titleText,18);heading.setMaxLines(Integer.MAX_VALUE);heading.setTypeface(UI_MEDIUM);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));addDeviceStatus(header);page.addView(header);page.addView(content,new LinearLayout.LayoutParams(-1,0,1));LinearLayout footer=new LinearLayout(this);footer.setPadding(0,dp(6),0,0);boolean einkPanel=DeviceProfile.eink(this);if(!einkPanel)footer.addView(button("Đóng",panel::dismiss),new LinearLayout.LayoutParams(0,-2,1));if(apply!=null){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(!einkPanel)lp.setMargins(dp(6),0,0,0);footer.addView(button("Áp dụng",()->{apply.run();panel.dismiss();}),lp);}if(footer.getChildCount()>0)page.addView(footer);if(DeviceProfile.eink(this))panel.setOnKeyListener((dialog,key,event)->{if(key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN)return false;if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){if(content instanceof SettingsPages)((SettingsPages)content).turn(key==KeyEvent.KEYCODE_VOLUME_DOWN?1:-1);else if(content instanceof ScrollView)snapSettingsScroll((ScrollView)content,key==KeyEvent.KEYCODE_VOLUME_DOWN);}return true;});panel.getWindow().setWindowAnimations(0);panel.getWindow().setLayout(-1,-1);panel.setContentView(page);EinkStyle.immersive(panel.getWindow());EinkStyle.watch(panel.getWindow().getDecorView());panel.show();EinkStyle.trackDialog(panel);panel.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);return panel;}
  private void bookMenu(Store.Book b){boolean autoDl=prefs.getBoolean("auto_dl_"+b.id,false);String[] labels={"Mục lục / chọn chương","Tải tất cả chương","Tải tự động khi sạc: "+(autoDl?"Bật":"Tắt"),"Tải lại mục lục","Mở trên HAKO",b.dropped?"Tiếp tục theo dõi":"Tạm ngưng / drop",b.pinned?"Bỏ ghim trong Yêu thích":"Ghim trong Yêu thích","Đã bắt kịp trên HAKO","Thông tin truyện","Xóa chương đã tải · giữ thông tin"};int[] icons={1,18,8,8,14,20,9,17,1,23};LinearLayout items=new LinearLayout(this);items.setOrientation(1);items.setPadding(0,dp(4),0,dp(4));ScrollView scroll=profileScroll();scroll.addView(items);for(int n=0;n<labels.length;n++){final int action=n;LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(Color.WHITE);bg.setStroke(dp(1),Color.BLACK);bg.setCornerRadius(dp(9));row.setBackground(bg);row.setPadding(dp(6),dp(4),dp(6),dp(4));IconButton glyph=new IconButton(this,icons[n],labels[n],()->{bookMenuDialog.dismiss();bookMenuAction(b,action);});glyph.setBackgroundColor(Color.TRANSPARENT);row.addView(glyph,new LinearLayout.LayoutParams(dp(48),dp(48)));TextView label=text(labels[n],15);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));row.setContentDescription(labels[n]);row.setOnClickListener(v->{bookMenuDialog.dismiss();bookMenuAction(b,action);});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(4));items.addView(row,lp);}bookMenuDialog=fullScreenPanel(b.title,scroll,null);bookMenuDialog.setOnKeyListener((dialog,key,event)->{if(key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN)return false;if(event.getAction()==KeyEvent.ACTION_DOWN)snapSettingsScroll(scroll,key==KeyEvent.KEYCODE_VOLUME_DOWN);return true;});}
  private void pushCurrentScreenForMenu(){
    final int mode=libraryListMode,first=currentList==null?0:currentList.getFirstVisiblePosition(),offset=currentList==null||currentList.getChildAt(0)==null?0:currentList.getChildAt(0).getTop();
    final String previousBook=bookId,section=tocSection,cid=chapterId;final boolean information=storyInformation;final StoryInfo info=currentStoryInfo;
    if(mode!=0){navStack.push(()->{if(mode==2||mode==3)frequentList(mode==3);else bookList(mode==1);if(currentList!=null)currentList.setSelectionFromTop(first,offset);});return;}
    if(previousBook.isEmpty())return;
    if(!cid.isEmpty()){navStack.push(()->openChapter(previousBook,cid));return;}
    navStack.push(()->{final TocState.Entry[] fresh={null};final List<VolumeGroup>[] groups=new List[]{null};taskOp("toc.menu_back","Đang trở lại…",()->{fresh[0]=TocState.load(this,previousBook);if(fresh[0]==null)fresh[0]=TocState.refresh(this,previousBook);if(fresh[0]!=null)groups[0]=preparedGroups(fresh[0]);return null;},()->{if(fresh[0]==null)return;tocEntry=fresh[0];tocGroups=groups[0];if(information&&info!=null)renderStoryInfo(info,fresh[0].book);else{tocSection=section;VolumeGroup match=null;for(VolumeGroup group:groups[0])if(group.name.equals(section))match=group;if(!section.isEmpty()&&match!=null){tocSection=match.name;renderVolumeChapters(fresh[0].book,match,fresh[0].chapters,fresh[0].read,match.readSummary);}else renderContents(fresh[0].book,fresh[0].chapters,groups[0]);}if(currentList!=null)currentList.setSelectionFromTop(first,offset);});});
  }
  private void bookMenuAction(Store.Book b,int w){if(((w==0||w==3)&&(libraryListMode!=0||storyInformation||!tocSection.isEmpty()||!chapterId.isEmpty()))||(w==8&&!storyInformation))pushCurrentScreenForMenu();if(w==0)contents(b);if(w==1)startDownloads(b.id,Repository.MODE_BOOK_ALL);if(w==2){boolean next=!prefs.getBoolean("auto_dl_"+b.id,false);libraryAction("Đã chọn tải tự động",()->{prefs.edit().putBoolean("auto_dl_"+b.id,next).apply();if(next)store.allowDownloads(b.id);return null;},next?"Đã bật tải tự động khi sạc":"Đã tắt tải tự động khi sạc");}if(w==3)task("Cập nhật mục lục…",()->{Repository.catalog(this,b,true);return null;},()->contents(b));if(w==4)browse(b.url);if(w==5)libraryAction("Đã chọn đổi theo dõi · "+b.title,()->{Store.Book fresh=store.book(b.id);if(fresh!=null)store.dropped(b.id,!fresh.dropped);return null;},"Đã lưu trạng thái theo dõi");if(w==6)libraryAction("Đã chọn đổi ghim · "+b.title,()->{Store.Book fresh=store.book(b.id);if(fresh!=null)store.pin(b.id,!fresh.pinned);return null;},"Đã lưu trạng thái ghim");if(w==7)markCaughtUp(b);if(w==8)openStoryInfo(new HakoParser.Link(b.id,b.title,b.url),false);if(w==9)libraryAction("Đã chọn xóa chương · "+b.title,()->{store.clearDownloaded(b.id);return null;},"Đã xóa chương · giữ thông tin và tiến trình");}

  private void addDialog() {
    EditText field = new EditText(this);
    field.setSingleLine(true);
    field.setHint("https://docln.sbs/truyen/…");
    field.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
    new ReaderDialogBuilder(this)
        .setTitle("Thêm truyện hoặc chương")
        .setView(field)
        .setPositiveButton("Thêm", (d, w) -> addUrl(field.getText().toString().trim()))
        .setNegativeButton("Hủy", null)
        .show();
  }

  private void addUrl(String u) {
    final Store.Book[] added={null};task(
        "Đang lấy mục lục…",
        () -> {
          Repository.add(this, u);added[0]=store.book(HakoParser.storyId(HakoParser.storyUrl(u)));
          return null;
        },
        () -> {
          Store.Book b = added[0];
          if (b != null) openBook(b);
        });
  }

  private void openStoryInfo(HakoParser.Link link,boolean force){
    leaveReader();StoryInfo opening=new StoryInfo();opening.id=link.id;opening.title=link.title;opening.url=link.url;opening.category=link.id.startsWith("ai-dich-")?"AI dịch":link.id.startsWith("sang-tac-")?"Sáng tác":"Truyện dịch";opening.summary="Đang lấy giới thiệu…";opening.fetchedAt=-1;renderStoryInfo(opening,null);
    final StoryInfo[] cached={null};final Store.Book[] book={null};final TocState.Entry[] detail={null};final List<VolumeGroup>[] groups=new List[]{null};
    taskOp("book.info_cache","Đang mở thông tin truyện…",()->{try{cached[0]=StoryInfo.load(this,link.id);}catch(Exception ignored){}book[0]=store.book(link.id);if(book[0]!=null){detail[0]=TocState.load(this,link.id);if(detail[0]==null)detail[0]=TocState.refresh(this,link.id);groups[0]=preparedGroups(detail[0]);}return null;},()->{
      boolean missingInfo=cached[0]==null;
      if(missingInfo&&book[0]!=null)cached[0]=StoryInfo.local(book[0],detail[0]==null?0:detail[0].chapters.size());
      if(cached[0]!=null){tocEntry=detail[0];tocGroups=groups[0]==null?new ArrayList<>():groups[0];renderStoryInfo(cached[0],book[0]);}
      if((force||missingInfo||cached[0].fetchedAt==0||(!DeviceProfile.eink(this)&&System.currentTimeMillis()-cached[0].fetchedAt>300000)||(!link.latestKey.isEmpty()&&!link.latestKey.equals(cached[0].latestKey)))&&ReadSync.connected(this))fetchStoryInfo(link);else if(force&&!ReadSync.connected(this))showActionFeedback("Đang offline · Dùng thông tin đã lưu");
    });
  }
  private void fetchStoryInfo(HakoParser.Link link){final StoryInfo[] info={null};final Store.Book[] book={null};final TocState.Entry[] detail={null};final List<VolumeGroup>[] groups=new List[]{null};
    taskOp("book.info","Đang lấy thông tin truyện…",()->{Repository.init(this);Repository.allowed(this);if(ServerSource.available(this)){try{JSONObject data=preparedView(link.url,true);applyPreparedBook(data);info[0]=StoryInfo.prepared(data.getJSONObject("book"));info[0].save(this);book[0]=store.book(info[0].id);detail[0]=TocState.refresh(this,info[0].id);groups[0]=preparedGroups(detail[0]);return null;}catch(Exception error){ServerSource.failed(this,error);}}ServerSource.directAllowed(this);String html=Repository.page(link.url,true);info[0]=StoryInfo.parse(html,link.url);if(info[0].id.isEmpty())throw new IOException("Không nhận dạng được truyện");store.putBook(new HakoParser.Link(info[0].id,info[0].title,info[0].url));java.util.List<HakoParser.Link> chapters=HakoParser.chapters(html,link.url);if(!chapters.isEmpty())store.catalog(info[0].id,chapters);info[0].save(this);book[0]=store.book(info[0].id);detail[0]=TocState.refresh(this,info[0].id);groups[0]=preparedGroups(detail[0]);return null;},()->{tocEntry=detail[0];tocGroups=groups[0];int previousY=currentScroll==null?0:currentScroll.getScrollY();renderStoryInfo(info[0],book[0]);if(currentScroll!=null)currentScroll.post(()->currentScroll.scrollTo(0,previousY));});
  }
  private void showStorySection(String section){storySection=section;if(currentStoryInfo!=null){StoryInfo saved=currentStoryInfo;Store.Book b=detailBook;renderStoryInfo(saved,b);}}
  private Store.Book detailBook;private final Set<String> phoneOpenVolumes=new HashSet<>();private int restoreDetailY=-1;
  private String storySection="Tổng quan",sectionBook="";
  private void renderStoryInfo(StoryInfo info,Store.Book b){
    if(info==null)return;detailBook=b;
    if(!info.id.equals(sectionBook)){sectionBook=info.id;storySection="Tổng quan";phoneOpenVolumes.clear();restoreDetailY=-1;}
    reset();storyInformation=true;currentStoryInfo=info;bookId=info.id;chapterId="";
    boolean eink=DeviceProfile.eink(this);
    LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(new IconButton(this,4,"Quay lại",this::goBack),new LinearLayout.LayoutParams(dp(48),dp(48)));
    header.addView(BookUi.text(this,"Thông tin truyện",18,true),new LinearLayout.LayoutParams(0,-2,1));
    if(b!=null)header.addView(new IconButton(this,15,"Menu truyện",()->bookMenu(b)),new LinearLayout.LayoutParams(dp(48),dp(48)));addDeviceStatus(header,false);root.addView(header);
    status=BookUi.text(this,SystemClock.elapsedRealtime()<libraryActionUntil?libraryActionText:"",13,false);status.setMinLines(1);status.setPadding(dp(12),0,dp(12),0);root.addView(status);

    if(eink)einkStoryPages(info,b);else{
    LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(16),dp(8),dp(16),dp(16));
    {
      {LinearLayout identity=new LinearLayout(this);boolean narrow=getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density<360||getResources().getConfiguration().fontScale>1.25f;identity.setOrientation(narrow?1:0);if(narrow)identity.setGravity(Gravity.CENTER_HORIZONTAL);ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setContentDescription("Ảnh bìa "+info.title);identity.addView(cover,new LinearLayout.LayoutParams(dp(88),dp(126)));loadCover(cover,info.cover,info.coverRemote);LinearLayout labels=new LinearLayout(this);labels.setOrientation(1);labels.setPadding(narrow?0:dp(12),0,0,0);labels.addView(BookUi.text(this,info.title,22,true));if(!info.author.isEmpty())labels.addView(BookUi.text(this,"Tác giả: "+info.author,14,false));if(!info.artist.isEmpty())labels.addView(BookUi.text(this,"Họa sĩ: "+info.artist,14,false));identity.addView(labels,narrow?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1));body.addView(identity);}
      BookUi.gap(body,6);body.addView(BookUi.text(this,info.category+(info.status.isEmpty()?"":" · "+info.status),14,false));
      BookUi.Flow tags=BookUi.flow(this);for(String tag:jsonStrings(info.tags))BookUi.tag(tags,tag);body.addView(tags,new LinearLayout.LayoutParams(-1,-2));
      BookUi.gap(body,8);LinearLayout metadata=new LinearLayout(this);metadata.setOrientation(1);BookUi.Flow stats=BookUi.flow(this);if(info.chapters>0)BookUi.statistic(stats,"Chương",String.valueOf(info.chapters));BookUi.statistic(stats,"Lượt xem",info.views);BookUi.statistic(stats,"Đánh giá",info.rating);BookUi.statistic(stats,"Cập nhật",info.updatedText);metadata.addView(stats,new LinearLayout.LayoutParams(-1,-2));
      for(String line:jsonStrings(info.details))if(!line.isEmpty()&&!line.contains(info.status)&&!line.startsWith("Tác giả")&&!line.startsWith("Họa sĩ"))metadata.addView(BookUi.text(this,line,14,false));
      for(String line:jsonStrings(info.statistics))if(!line.isEmpty())metadata.addView(BookUi.text(this,line,14,false));
      body.addView(metadata);
      BookUi.divider(body);
      if(b!=null){Button read=button(b.current.isEmpty()?"Đọc ngay":"Đọc tiếp",()->{navStack.push(()->openStoryInfo(new HakoParser.Link(info.id,info.title,info.url),false));openChapter(b.id,"");});android.graphics.drawable.GradientDrawable primary=new android.graphics.drawable.GradientDrawable();primary.setColor(Color.rgb(34,79,66));primary.setCornerRadius(dp(12));read.setBackground(primary);read.setTextColor(Color.WHITE);body.addView(read,new LinearLayout.LayoutParams(-1,-2));
        BookUi.gap(body,8);BookUi.Flow actions=BookUi.flow(this);Button favorite=button(b.pinned?"♥ Đã yêu thích":"♡ Yêu thích",()->{});favorite.setOnClickListener(v->libraryAction("Đang lưu yêu thích…",()->{Store.Book fresh=store.book(b.id);if(fresh!=null){boolean value=!fresh.pinned;store.pin(b.id,value);runOnUiThread(()->favorite.setText(value?"♥ Đã yêu thích":"♡ Yêu thích"));}return null;},"Đã lưu yêu thích"));actions.addView(favorite);actions.addView(button("↓ Tải xuống",()->bookMenu(b)));body.addView(actions,new LinearLayout.LayoutParams(-1,-2));
          body.addView(button("Mục lục · chọn tập / chương",()->{navStack.push(()->openStoryInfo(new HakoParser.Link(info.id,info.title,info.url),false));contents(b);}));
      }
    }
    {BookUi.gap(body,12);body.addView(BookUi.text(this,"Giới thiệu",18,true));body.addView(BookUi.text(this,info.summary.isEmpty()?"Chưa có giới thiệu đã lưu.":info.summary,17,false));}
    if(b!=null&&tocGroups!=null&&!tocGroups.isEmpty()){BookUi.divider(body);body.addView(BookUi.text(this,"Mục lục theo tập",18,true));for(VolumeGroup group:tocGroups)addPhoneVolume(body,info,b,group,tocEntry==null?Collections.emptySet():tocEntry.read);}

    ScrollView scroll=profileScroll();scroll.addView(body);currentScroll=scroll;root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    }
    currentScroll.setFocusableInTouchMode(true);
    if(restoreDetailY>=0&&b!=null){final int saved=restoreDetailY;restoreDetailY=-1;currentScroll.post(()->{if(currentScroll!=null)currentScroll.scrollTo(0,saved);});}
  }
  // S4 (docs/S4_DISPLAY_104.md): facts first, synopsis on the same page and continued by page keys or the
  // buttons below it; reading actions stay docked at the bottom whatever the title and tag count.
  private void einkStoryPages(StoryInfo info,Store.Book b){
    LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(12),dp(4),dp(12),dp(4));
    storyLine(body,info.title,20,true);BookUi.gap(body,6);
    storyLine(body,joined(info.chapters>0?info.chapters+" chương":"",info.status,info.category),15,false);
    if(!info.updatedText.isEmpty()&&!info.updatedText.equals("Chưa rõ"))storyLine(body,"Cập nhật "+info.updatedText,15,false);
    if(!info.author.isEmpty())storyLine(body,"Tác giả: "+info.author,15,false);
    if(!info.artist.isEmpty())storyLine(body,"Họa sĩ: "+info.artist,15,false);
    for(String line:jsonStrings(info.details))if(!line.isEmpty()&&(info.status.isEmpty()||!line.contains(info.status))&&!line.startsWith("Tác giả")&&!line.startsWith("Họa sĩ"))storyLine(body,line,15,false);
    storyLine(body,joined(info.rating.isEmpty()?"":"★ "+info.rating,info.views.isEmpty()?"":info.views+" lượt xem"),15,false);
    for(String line:jsonStrings(info.statistics))storyLine(body,line,15,false);
    BookUi.gap(body,6);BookUi.Flow tags=new BookUi.Flow(this,dp(6),dp(3));for(String tag:jsonStrings(info.tags))BookUi.tag(tags,tag);
    for(int n=0;n<tags.getChildCount();n++){TextView tag=(TextView)tags.getChildAt(n);tag.setPadding(dp(5),dp(2),dp(5),dp(2));tag.setTextSize(14);}body.addView(tags,new LinearLayout.LayoutParams(-1,-2));
    View rule=new View(this);rule.setBackgroundColor(Color.BLACK);LinearLayout.LayoutParams ruled=new LinearLayout.LayoutParams(-1,1);ruled.setMargins(0,dp(6),0,dp(4));body.addView(rule,ruled);
    storyLine(body,"Giới thiệu",16,true);
    TextView synopsis=BookUi.text(this,info.summary.isEmpty()?"Chưa có giới thiệu đã lưu.":info.summary,16,false);synopsis.setTag("reader_synopsis");synopsis.setPadding(0,0,0,0);synopsis.setIncludeFontPadding(false);synopsis.setTypeface(selectedReaderTypeface());synopsis.setTextSize(prefs.getFloat("size2",22f));synopsis.setLineSpacing(0,prefs.getFloat("line",1.30f));body.addView(synopsis);
    SettingsPages pages=new SettingsPages(this,body).labels("← Trang trước","Trang sau →");currentScroll=pages.viewport();root.addView(pages,new LinearLayout.LayoutParams(-1,0,1));
    if(b==null)return;
    LinearLayout dock=new LinearLayout(this);dock.setOrientation(1);dock.setPadding(dp(12),dp(2),dp(12),dp(4));
    Button read=button(b.current.isEmpty()?"Đọc ngay":"Đọc tiếp",()->{navStack.push(()->openStoryInfo(new HakoParser.Link(info.id,info.title,info.url),false));openChapter(b.id,"");});
    android.graphics.drawable.GradientDrawable primary=new android.graphics.drawable.GradientDrawable();primary.setColor(Color.BLACK);primary.setCornerRadius(dp(6));read.setBackground(primary);read.setTextColor(Color.WHITE);
    dock.addView(read,new LinearLayout.LayoutParams(-1,dp(48)));BookUi.gap(dock,6);
    Button favorite=button(b.pinned?"♥ Đã thích":"♡ Yêu thích",()->{});favorite.setOnClickListener(v->libraryAction("Đang lưu yêu thích…",()->{Store.Book fresh=store.book(b.id);if(fresh!=null){boolean value=!fresh.pinned;store.pin(b.id,value);runOnUiThread(()->favorite.setText(value?"♥ Đã thích":"♡ Yêu thích"));}return null;},"Đã lưu yêu thích"));
    Button toc=button("Mục lục",()->{navStack.push(()->openStoryInfo(new HakoParser.Link(info.id,info.title,info.url),false));contents(b);});
    Button download=button("↓ Tải chữ",()->bookMenu(b));
    LinearLayout tools=new LinearLayout(this);for(Button tool:new Button[]{favorite,toc,download}){tool.setTextSize(14);tools.addView(tool,new LinearLayout.LayoutParams(0,dp(48),1));}
    dock.addView(tools);root.addView(dock);
  }
  private void storyLine(LinearLayout body,String value,int size,boolean strong){if(value.isEmpty())return;TextView line=BookUi.text(this,value,size,strong);line.setPadding(0,0,0,0);line.setIncludeFontPadding(false);line.setLineSpacing(0,1);body.addView(line);}
  private static String joined(String... parts){StringBuilder result=new StringBuilder();for(String part:parts)if(part!=null&&!part.isEmpty()&&!part.equals("Chưa rõ")){if(result.length()>0)result.append(" · ");result.append(part);}return result.toString();}
  private void addPhoneVolume(LinearLayout body,StoryInfo info,Store.Book book,VolumeGroup group,Set<String> read){
    LinearLayout chapters=new LinearLayout(this);chapters.setOrientation(1);final boolean[] built={false};Button toggle=button("▸ "+group.name+" · "+group.chapters.size()+" chương",()->{});body.addView(toggle);body.addView(chapters,new LinearLayout.LayoutParams(-1,-2));
    Runnable build=()->{if(!built[0]){built[0]=true;appendPhoneChapters(chapters,info,book,group.chapters,read,0);}};
    boolean current=false;for(Store.Chapter ch:group.chapters)if(ch.id.equals(book.current))current=true;
    if(current&&phoneOpenVolumes.isEmpty())phoneOpenVolumes.add(group.name);
    boolean opened=phoneOpenVolumes.contains(group.name);chapters.setVisibility(opened?View.VISIBLE:View.GONE);if(opened){build.run();toggle.setText("▾ "+group.name+" · "+group.chapters.size()+" chương");}
    toggle.setOnClickListener(v->{boolean show=chapters.getVisibility()!=View.VISIBLE;if(show){phoneOpenVolumes.add(group.name);build.run();}else phoneOpenVolumes.remove(group.name);chapters.setVisibility(show?View.VISIBLE:View.GONE);toggle.setText((show?"▾ ":"▸ ")+group.name+" · "+group.chapters.size()+" chương");});
  }
  private void appendPhoneChapters(LinearLayout parent,StoryInfo info,Store.Book book,List<Store.Chapter> rows,Set<String> read,int start){
    int end=Math.min(rows.size(),start+40);for(int i=start;i<end;i++){Store.Chapter ch=rows.get(i);String state=ch.id.equals(book.current)?"Đang đọc":read.contains(ch.id)?"Đã đọc":"Chưa đọc";Button item=button(ch.title+"\n"+state+" · "+(ch.ready?"Đã tải":"Chưa tải"),()->{final int y=currentScroll==null?0:currentScroll.getScrollY();navStack.push(()->{restoreDetailY=y;openStoryInfo(new HakoParser.Link(info.id,info.title,info.url),false);});openChapter(book.id,ch.id);});item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);item.setTextSize(15);parent.addView(item,new LinearLayout.LayoutParams(-1,-2));}
    if(end<rows.size()){Button more=button("Xem thêm chương ("+end+"/"+rows.size()+")",()->{});more.setOnClickListener(v->{parent.removeView(more);appendPhoneChapters(parent,info,book,rows,read,end);});parent.addView(more);}
  }
  private List<String> jsonStrings(JSONArray rows){List<String> result=new ArrayList<>();if(rows!=null)for(int n=0;n<rows.length();n++)result.add(rows.optString(n));return result;}
  private void addSourceLines(LinearLayout body,JSONArray rows){for(String line:jsonStrings(rows))if(!line.isEmpty())body.addView(text(line,14));}
  private void clearDownloadedDialog(Store.Book b){new ReaderDialogBuilder(this).setTitle("Xóa chương đã tải?").setMessage("Chỉ xóa chữ và ảnh đã tải của bộ này. Giữ thông tin, mục lục, yêu thích và tiến trình đọc. Tải nền của bộ này dừng cho đến khi bạn chọn tải lại.").setPositiveButton("Xóa chương",(d,w)->taskOp("book.clear","Đang xóa chương đã tải…",()->{store.clearDownloaded(b.id);return null;},()->{preparedCache=null;preparedCacheKey="";message("Đã xóa nội dung tải về; thông tin và tiến trình truyện được giữ.");})).setNegativeButton("Giữ lại",null).show();}

  private int resolveTargetIndex(Store.Book b, List<Store.Chapter> chs) {
    // List rows and Back callbacks may still carry the position from before reading.
    List<String> ids=new ArrayList<>();Set<String> images=new HashSet<>(),read=new HashSet<>();
    String current=b.current,tip=prefs.getString("read_tip_"+b.id,"");
    for(Store.Chapter chapter:chs){ids.add(chapter.id);if(store.ignoredForReading(chapter))images.add(chapter.id);}
    int end=ids.indexOf(tip);for(int i=0;i<=end;i++)read.add(ids.get(i));
    if(images.contains(current))current=prefs.getString("reading_text_"+b.id,"");
    int index=ReadingNavigation.resume(ids,current,read,images);
    return index<0?0:index; // An all-image book remains manually accessible from its TOC.
  }

  private void openBookContents(Store.Book b){if(b==null)return;contents(b);}
  private void chapterHeader(Store.Book b,Store.Chapter target,String section,String count){
    TextView name=text(b.title,17);name.setTypeface(UI_MEDIUM);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setPadding(dp(8),dp(3),dp(8),dp(3));root.addView(name);
    LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(new IconButton(this,4,"Quay lại",this::goBack),new LinearLayout.LayoutParams(dp(48),dp(44)));
    Button resume=button(b.current.isEmpty()?"Bắt đầu":"Đọc tiếp",()->openChapter(b.id,""));resume.setTextSize(13);resume.setPadding(dp(3),0,dp(3),0);
    header.addView(resume,new LinearLayout.LayoutParams(0,dp(44),1));
    header.addView(new IconButton(this,b.pinned?19:9,b.pinned?"Bỏ ghim":"Ghim để dễ tìm",()->libraryAction("Đã chọn đổi ghim · "+b.title,()->{Store.Book latest=store.book(b.id);if(latest!=null)store.pin(b.id,!latest.pinned);return null;},"Đã lưu trạng thái ghim")),new LinearLayout.LayoutParams(dp(48),dp(44)));
    header.addView(new IconButton(this,18,"Tải toàn bộ",()->startDownloads(b.id,Repository.MODE_BOOK_ALL)),new LinearLayout.LayoutParams(dp(48),dp(44)));
    IconButton sort=new IconButton(this,21,"Sắp xếp chương",()->{
      prefs.edit().putBoolean("chapter_desc_"+b.id,!prefs.getBoolean("chapter_desc_"+b.id,false)).apply();
      if(tocEntry!=null&&b.id.equals(tocEntry.book.id)){if(tocSection.isEmpty())renderContents(tocEntry.book,tocEntry.chapters,tocGroups);else for(VolumeGroup group:tocGroups)if(group.name.equals(tocSection)){renderVolumeChapters(tocEntry.book,group,tocEntry.chapters,tocEntry.read,group.readSummary);break;}}
    });sort.setContentDescription(prefs.getBoolean("chapter_desc_"+b.id,false)?"Mới trước ⇅":"Cũ trước ⇅");header.addView(sort,new LinearLayout.LayoutParams(dp(40),dp(40)));
    header.addView(new IconButton(this,15,"Menu truyện",()->bookMenu(b)),new LinearLayout.LayoutParams(dp(48),dp(44)));
    header.setPadding(dp(2),dp(2),dp(2),dp(2));for(int n=0;n<header.getChildCount();n++){View cell=header.getChildAt(n);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(cell==resume?0:dp(40),dp(40),cell==resume?1:0);lp.setMargins(dp(2),0,dp(2),0);cell.setLayoutParams(lp);}
    addDeviceStatus(header,false);root.addView(header);
    TextView info=new TextView(this);info.setText(section+" · "+count);info.setTextSize(13);info.setTextColor(MUTED);
    info.setSingleLine(true);info.setEllipsize(android.text.TextUtils.TruncateAt.END);info.setPadding(dp(8),dp(2),dp(8),dp(4));root.addView(info);
  }

  private void openBook(Store.Book b){if(b!=null){navStack.push(()->contents(b));openChapter(b.id,"");}}
  private void openBookDirect(Store.Book b){openBook(b);}

  private static class VolumeGroup {
    String name;
    String readSummary="";
    List<Store.Chapter> chapters = new ArrayList<>();
    List<String> cleanTitles = new ArrayList<>();
  }

  private List<VolumeGroup> groupChapters(List<Store.Chapter> chs) {
    List<VolumeGroup> list = new ArrayList<>();
    if (chs == null || chs.isEmpty()) return list;

    boolean hasExplicit = false;
    for (Store.Chapter c : chs) {
      if (c.title != null && (c.title.contains(" · ") || c.title.matches("^(?i)(Tập\\s*\\d+|Vol\\s*\\d+|Quyển\\s*\\d+|Arc\\s*\\d+|Phần\\s*\\d+).*"))) {
        hasExplicit = true;
        break;
      }
    }

    if (hasExplicit) {
      Map<String, VolumeGroup> map = new LinkedHashMap<>();
      for (Store.Chapter c : chs) {
        if(HakoParser.readingShortcutTitle(c.title))continue;
        String volName = "Tập khác";
        String cleanTitle = c.title;
        if (c.title.contains(" · ")) {
          String[] parts = c.title.split(" · ", 2);
          volName = parts[0].trim();
          cleanTitle = parts[1].trim();
        } else {
          java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?i)(Tập\\s*\\d+[^:-]*|Vol\\s*\\d+[^:-]*|Quyển\\s*\\d+[^:-]*|Arc\\s*\\d+[^:-]*|Phần\\s*\\d+[^:-]*)[\\s:-]*(.*)$").matcher(c.title);
          if (m.find()) {
            volName = m.group(1).trim();
            cleanTitle = (m.group(2) != null && !m.group(2).trim().isEmpty()) ? m.group(2).trim() : c.title;
          }
        }
        VolumeGroup vg = map.get(volName);
        if (vg == null) {
          vg = new VolumeGroup();
          vg.name = volName;
          map.put(volName, vg);
          list.add(vg);
        }
        vg.chapters.add(c);
        vg.cleanTitles.add(cleanTitle);
      }
    } else if (chs.size() > 20) {
      int blockSize = 20;
      for (int i = 0; i < chs.size(); i++) {
        int volIdx = i / blockSize + 1;
        int startCh = (volIdx - 1) * blockSize + 1;
        int endCh = Math.min(chs.size(), volIdx * blockSize);
        String volName = "Tập " + volIdx + " (Chương " + startCh + " – " + endCh + ")";
        VolumeGroup vg = null;
        for (VolumeGroup existing : list) {
          if (existing.name.equals(volName)) { vg = existing; break; }
        }
        if (vg == null) {
          vg = new VolumeGroup();
          vg.name = volName;
          list.add(vg);
        }
        vg.chapters.add(chs.get(i));
        vg.cleanTitles.add(chs.get(i).title);
      }
    } else {
      VolumeGroup vg = new VolumeGroup();
      vg.name = "Toàn bộ chương";
      vg.chapters.addAll(chs);
      for (Store.Chapter c : chs) vg.cleanTitles.add(c.title);
      list.add(vg);
    }
    list.removeIf(group->group.chapters.isEmpty());
    return list;
  }

  private TocState.Entry tocEntry;private List<VolumeGroup> tocGroups;private String tocSection="";
  private List<VolumeGroup> preparedGroups(TocState.Entry entry){List<VolumeGroup> groups=groupChapters(entry.chapters);for(VolumeGroup group:groups)group.readSummary=groupLabel(entry,group);return groups;}
  private String groupLabel(TocState.Entry entry,VolumeGroup group){int unread=0;for(Store.Chapter ch:group.chapters)if(!store.ignoredForReading(ch)&&!entry.read.contains(ch.id))unread++;return unread+" chương chưa đọc";}
  private void contents(Store.Book b) {
    if(b==null)return;TocState.Entry warm=TocState.peek(b.id);
    if(warm!=null&&warm==tocEntry&&tocGroups!=null){Diagnostics.count("toc.ui_hit");tocSection="";renderContents(warm.book,warm.chapters,tocGroups);return;}
    final TocState.Entry[] entry={null};final List<VolumeGroup> groups=new ArrayList<>();final boolean[] restored={false};
    task("Đang mở mục lục…",()->{entry[0]=TocState.load(this,b.id);restored[0]=entry[0]!=null&&warm==null;if(entry[0]==null)entry[0]=TocState.refresh(this,b.id);if(entry[0]!=null&&entry[0].chapters.isEmpty()){Repository.catalog(this,b);entry[0]=TocState.refresh(this,b.id);}if(entry[0]!=null)groups.addAll(preparedGroups(entry[0]));return null;},()->{
      if(entry[0]==null)return;tocEntry=entry[0];tocGroups=groups;tocSection="";renderContents(entry[0].book,entry[0].chapters,groups);
      if(restored[0])io.execute(()->{try{TocState.Entry fresh=TocState.refresh(this,b.id);List<VolumeGroup> updated=preparedGroups(fresh);runOnUiThread(()->{if(isDestroyed()||!b.id.equals(bookId)||!chapterId.isEmpty()||tocEntry!=entry[0])return;int position=currentList==null?0:currentList.getFirstVisiblePosition();String section=tocSection;tocEntry=fresh;tocGroups=updated;if(section.isEmpty())renderContents(fresh.book,fresh.chapters,updated);else for(VolumeGroup group:updated)if(group.name.equals(section)){renderVolumeChapters(fresh.book,group,fresh.chapters,fresh.read,group.readSummary);break;}if(currentList!=null)currentList.setSelection(position);});}catch(Exception error){Diagnostics.failure("toc.reconcile",error);}});
    });
  }

  private void renderContents(Store.Book b,List<Store.Chapter> chs,List<VolumeGroup> groups) {
    if (chs.isEmpty()) {
      message("Chưa có mục lục. Kết nối mạng và chọn Tải lại mục lục.");
      return;
    }
    if (groups.size() == 1) {
      volumeChapters(b, groups.get(0));
      return;
    }

    leaveReader();reset();bookId=b.id;chapterId="";
    int targetIdx = resolveTargetIndex(b, chs);
    Store.Chapter targetCh = chs.get(targetIdx);

    chapterHeader(b, targetCh, "Chọn tập", groups.size()+" tập · "+chs.size()+" chương");

    PagedBookList list = new PagedBookList(this);list.compact();
    currentList = list;
    list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    list.setDrawSelectorOnTop(false);
    list.setDivider(new android.graphics.drawable.ColorDrawable(Color.BLACK));
    list.setDividerHeight(dp(1));

    list.setAdapter(new ArrayAdapter<VolumeGroup>(this, 0, groups) {
      public View getView(int p, View convert, ViewGroup parent) {
        VolumeGroup vg = getItem(p);
        boolean containsTarget = false;
        for (Store.Chapter c : vg.chapters) {
          if (c.id.equals(targetCh.id)) { containsTarget = true; break; }
        }

        LinearLayout card = new LinearLayout(MainActivity.this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutParams(new AbsListView.LayoutParams(-1,list.rowHeight(p)));
        card.setPadding(dp(8), dp(4), dp(8), dp(4));
        card.setBackgroundColor(containsTarget ? Color.rgb(240, 240, 240) : Color.WHITE);

        LinearLayout top = new LinearLayout(MainActivity.this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleView = new TextView(MainActivity.this);
        titleView.setText(vg.name);
        titleView.setTextSize(16);
        titleView.setMaxLines(Integer.MAX_VALUE);titleView.setEllipsize(null);
        titleView.setTypeface(UI_MEDIUM);
        titleView.setTextColor(Color.BLACK);
        top.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));

        if (containsTarget) {
          TextView badge = new TextView(MainActivity.this);
          badge.setText("ĐANG ĐỌC");
          badge.setTextSize(13);
          badge.setTextColor(Color.WHITE);
          badge.setBackgroundColor(Color.BLACK);
          badge.setTypeface(UI_MEDIUM);
          badge.setPadding(dp(5), dp(1), dp(5), dp(1));
          LinearLayout.LayoutParams lpBadge = new LinearLayout.LayoutParams(-2, -2);
          lpBadge.setMargins(dp(6), 0, 0, 0);
          top.addView(badge, lpBadge);
        }
        card.addView(top);

        int downloaded = 0;
        for (Store.Chapter c : vg.chapters) if (c.ready) downloaded++;
        String info = vg.chapters.size() + " chương · Đã tải " + downloaded + "/" + vg.chapters.size() + " ch";
        TextView subView = new TextView(MainActivity.this);
        subView.setText(info);
        subView.setTextSize(13);
        subView.setSingleLine(true);subView.setEllipsize(null);
        subView.setTextColor(MUTED);
        subView.setPadding(0, dp(4), 0, 0);
        subView.setText(subView.getText()+" · "+vg.readSummary);
        card.addView(subView);

        list.fitCard(card);return card;
      }
    });

    list.setOnItemClickListener((a, v, p, id) -> {
      navStack.push(() -> contents(b));
      volumeChapters(b, groups.get(p));
    });

    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    addLibraryPageCounter(list);
    status();
  }

  private void volumeChapters(Store.Book b, VolumeGroup vg) {
    TocState.Entry warm=TocState.peek(b.id);if(warm!=null&&warm==tocEntry){Diagnostics.count("toc.volume_hit");tocSection=vg.name;renderVolumeChapters(warm.book,vg,warm.chapters,warm.read,groupLabel(warm,vg));return;}
    final TocState.Entry[] entry={null};final List<VolumeGroup> groups=new ArrayList<>();
    task("Đang mở tập…",()->{entry[0]=TocState.refresh(this,b.id);if(entry[0]!=null)groups.addAll(preparedGroups(entry[0]));return null;},()->{if(entry[0]==null)return;tocEntry=entry[0];tocGroups=groups;for(VolumeGroup group:groups)if(group.name.equals(vg.name)){tocSection=group.name;renderVolumeChapters(entry[0].book,group,entry[0].chapters,entry[0].read,group.readSummary);return;}contents(entry[0].book);});
  }
  private void renderVolumeChapters(Store.Book b,VolumeGroup vg,List<Store.Chapter> allChs,Set<String> read,String label){
    if(allChs.isEmpty())return;
    leaveReader();reset();bookId=b.id;chapterId="";
    int targetIdx=resolveTargetIndex(b,allChs);Store.Chapter targetCh=allChs.get(targetIdx);
    chapterHeader(b,targetCh,vg.name,vg.chapters.size()+" chương · "+label);

    final List<Store.Chapter> display=new ArrayList<>(vg.chapters);
    final Map<String,String> clean=new HashMap<>();for(int i=0;i<vg.chapters.size();i++)clean.put(vg.chapters.get(i).id,i<vg.cleanTitles.size()?vg.cleanTitles.get(i):vg.chapters.get(i).title);
    if(prefs.getBoolean("chapter_desc_"+b.id,false))Collections.reverse(display);

    List<String> labels = new ArrayList<>();
    for (int n = 0; n < display.size(); n++) {
      Store.Chapter c = display.get(n);
      boolean isTarget = c.id.equals(targetCh.id);
      boolean wasRead = read.contains(c.id);
      String prefix = store.ignoredForReading(c)?"[Minh họa] ":
          isTarget?(wasRead?"✓ [Đã đọc tới] ":"▶ [Đang đọc] "):wasRead?"✓ ":"• ";
      String statusIcon = c.ready ? "↓✓" : "↓";
      String chTitle = clean.get(c.id);
      labels.add(prefix + chTitle + (DeviceProfile.eink(this)?(c.ready?"":" · chưa tải"):" (" + statusIcon + ")"));
    }

    PagedBookList list = new PagedBookList(this);list.compact();
    currentList = list;
    list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    list.setDrawSelectorOnTop(false);
    list.setDivider(new android.graphics.drawable.ColorDrawable(Color.BLACK));
    list.setDividerHeight(dp(1));

    list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels) {
      public View getView(int p, View v, ViewGroup parent) {
        TextView t = (TextView) super.getView(p, v, parent);
        Store.Chapter c = display.get(p);
        boolean isTarget = c.id.equals(targetCh.id);
        t.setText(labels.get(p));
        t.setTextColor(Color.BLACK);
        t.setTypeface(isTarget ? UI_MEDIUM : UI_REGULAR);
        t.setTextSize(16);
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setLayoutParams(new AbsListView.LayoutParams(-1,list.rowHeight(p)));
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        if (isTarget) {
          t.setBackgroundColor(Color.rgb(230, 230, 230));
        } else {
          t.setBackgroundColor(Color.WHITE);
        }
        list.fitCard(t);return t;
      }
    });

    list.setOnItemLongClickListener((a,v,p,id)->{message(display.get(p).title);return true;});
    list.setOnItemClickListener((a, v, p, id) -> {
      navStack.push(() -> volumeChapters(b, vg));
      openChapter(b.id, display.get(p).id);
    });

    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    addLibraryPageCounter(list);
    // Note: Starts from TOP (Chapter 1) by default! No auto-scrolling to hide Chapter 1!
    status();
  }
  private static final class OpenResult {Store.Book book;Store.Chapter chapter;NativeReader.Prepared content;int remaining;}
  private NativeReader.Prepared preparedCache;private String preparedCacheKey="";
  private void openChapter(String bid,String requested){final boolean sharedResume=nativeReader==null&&requested.isEmpty();flushReaderSave();final java.util.concurrent.Future<?> checkpoint=lastReaderSave;
    final int request=++chapterOpenRequest;final long begun=Diagnostics.now();
    if(!Repository.activeBook.equals(bid)){leaveReader();Repository.activeBook=bid;}
    Repository.cancel.set(false);final boolean visit=!visitSession.equals(bid);final OpenResult result=new OpenResult();
    final float density=getResources().getDisplayMetrics().density;final int width=getResources().getDisplayMetrics().widthPixels,height=getResources().getDisplayMetrics().heightPixels;
    final int para=prefs.getInt("paraSpaceDp",8),indent=prefs.getInt("indentDp",9);
    if(nativeReader!=null)nativeReader.setNotice("Đang load chương…");
    task("Đang mở chương…",()->{
      if(checkpoint!=null)checkpoint.get();
      if(request!=chapterOpenRequest)return null;
      if(sharedResume)ServerBridge.resumePosition(this,bid);
      Store.Selection selected=store.selectForReading(bid,requested);
      if(selected==null&&requested.isEmpty()){Store.Book book=store.book(bid);if(book!=null)Repository.catalog(this,book);selected=store.selectForReading(bid,requested);}
      if(selected==null)throw new IOException("Không tìm thấy chương trong mục lục.");
      Store.Chapter chapter=selected.chapter;store.allowDownloads(bid);
      if(!store.readable(chapter.id)){runOnUiThread(()->{if(request==chapterOpenRequest&&status!=null)status.setText("Đang tải chương đã chọn…");});Repository.download(this,chapter);if(!store.readable(chapter.id))throw new IOException("Nội dung chưa lưu thành công.");}
      if(request!=chapterOpenRequest)return null;
      ServerBridge.remapResume(this,bid,chapter.id);
      File file=store.html(chapter.id);String key=chapter.id+":"+store.displayFingerprint(chapter.id)+":"+para+":"+indent+":"+density+":"+width+":"+height;
      if(key.equals(preparedCacheKey)&&preparedCache!=null){result.content=preparedCache;Diagnostics.count("reader.prepared_hit");}
      else{String html=Store.read(file);result.content=NativeReader.prepare(html,store.dir(chapter.id),density,width,height,para,indent,DeviceProfile.images(this));if(html.length()<=256000){preparedCache=result.content;preparedCacheKey=key;}else{preparedCache=null;preparedCacheKey="";}}
      result.book=store.book(bid);result.chapter=chapter;result.remaining=store.unread(bid);
      if(visit&&request==chapterOpenRequest)store.visited(bid);
      return null;
    },()->{if(request!=chapterOpenRequest||result.chapter==null)return;hideBoundaryPrompt();showPreparedReader(bid,result.chapter.id,result.book,result.chapter,result.content);if(nativeReader!=null)nativeReader.setRemainingChapters(result.remaining);Diagnostics.elapsed("reader.open_to_ui",begun);});
  }
  void bridgeResume(String bid,String cid,Runnable importPosition){flushReaderSave();final java.util.concurrent.Future<?> checkpoint=lastReaderSave;nativeReader=null;ServerBridge.activeBook="";readerReady=false;io.execute(()->{try{if(checkpoint!=null)checkpoint.get();importPosition.run();runOnUiThread(()->showReader(bid,cid));}catch(Exception e){runOnUiThread(()->message("Chưa nhận được vị trí. Tiến độ trên máy được giữ."));}});}
  private void showReader(String bid,String cid){openChapter(bid,cid);}

  /** S4: an icon alone is a guess on a 6-inch panel; each reader tool also shows a short word under it. */
  /** S4 reader bars: square icon cells, no words (the icons say it), each frame apart from its neighbour. */
  private void squareTools(LinearLayout tools){if(!DeviceProfile.eink(this))return;int side=getResources().getDisplayMetrics().widthPixels/Math.max(1,tools.getChildCount());for(int j=0;j<tools.getChildCount();j++){ViewGroup.LayoutParams lp=tools.getChildAt(j).getLayoutParams();lp.height=side;}}
  private void toolCell(View view){if(DeviceProfile.eink(this))return;android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(Color.WHITE);bg.setStroke(dp(1),Color.BLACK);bg.setCornerRadius(dp(6));view.setBackground(bg);int side=DeviceProfile.eink(this)?1:2;if(view.getLayoutParams() instanceof LinearLayout.LayoutParams)((LinearLayout.LayoutParams)view.getLayoutParams()).setMargins(dp(side),dp(2),dp(side),dp(2));}
  /** S4: the tool bars sit over the page; a 1px black edge separates them from the text underneath. */
  private void edgeLine(View bar,boolean bottomEdge){if(!DeviceProfile.eink(this))return;android.graphics.drawable.LayerDrawable edge=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{new android.graphics.drawable.ColorDrawable(Color.BLACK),new android.graphics.drawable.ColorDrawable(Color.WHITE)});int px=Math.max(1,dp(1));if(bottomEdge)edge.setLayerInset(1,0,0,0,px);else edge.setLayerInset(1,0,px,0,0);bar.setBackground(edge);}
  private final java.util.concurrent.ExecutorService positionIo=java.util.concurrent.Executors.newSingleThreadExecutor();private java.util.concurrent.Future<?> lastReaderSave;
  private Runnable pendingReaderSave;private int unsavedPageTurns;
  private void flushReaderSave(){flushReaderSave(true);}
  private void flushReaderSave(boolean urgent){if(pendingReaderSave!=null){libraryHandler.removeCallbacks(readerSaveCheckpoint);Runnable save=pendingReaderSave;pendingReaderSave=null;unsavedPageTurns=0;lastReaderSave=positionIo.submit(()->{save.run();if(urgent)ServerBridge.kick(this);});}else if(urgent)ServerBridge.kick(this);}
  private final Runnable readerSaveCheckpoint=()->flushReaderSave(false);
  private void queueReaderSave(Runnable save,boolean completed){pendingReaderSave=save;libraryHandler.removeCallbacks(readerSaveCheckpoint);if(completed||++unsavedPageTurns>=8)flushReaderSave(completed);else libraryHandler.postDelayed(readerSaveCheckpoint,5000);}
  private void showPreparedReader(String bid,String cid,Store.Book b,Store.Chapter c,NativeReader.Prepared prepared){
    int pos=b.current.equals(cid)?b.pos:0;float fraction=b.current.equals(cid)?b.fraction:0;
    reset();bookId=bid;chapterId=cid;lastPos=pos;lastFraction=fraction;prefs.edit().putString("lastBook",bid).apply();
    visitSession=bid;

    topBar=new LinearLayout(this);
    topBar.setOrientation(1);
    topBar.setBackgroundColor(Color.WHITE);
    title=text(b.title+" · "+c.title,14);
    title.setSingleLine(false);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    title.setPadding(dp(8),dp(3),dp(8),dp(3));
    topBar.addView(title);

    LinearLayout topIcons=new LinearLayout(this);
    topIcons.setOrientation(0);
    topIcons.addView(new IconButton(this,2,b.followed?"Đã lưu tủ sách":"Thêm tủ sách",()->{
      saveBook();

    }),new LinearLayout.LayoutParams(0,dp(48),1));
    topIcons.getChildAt(0).setTag("reader.follow");
    topIcons.addView(new IconButton(this,17,"Đã đọc hết / Cập nhật HAKO",()->{
      markCaughtUp(b);
    }),new LinearLayout.LayoutParams(0,dp(48),1));
    topIcons.addView(new IconButton(this,8,"Tải lại chương này",()->{
      task("Tải lại chương…",()->{
        Repository.cancel.set(false);
        Repository.download(this,store.chapter(bid,cid),true);
        return null;
      },()->showReader(bid,cid));
    }),new LinearLayout.LayoutParams(0,dp(48),1));
    topIcons.addView(new IconButton(this,16,"Khóa/Mở cảm ứng",this::toggleTouchLock),new LinearLayout.LayoutParams(0,dp(48),1));
    topIcons.addView(new IconButton(this,14,"Mở trên web HAKO",()->{
      saveThen(()->browse(c.url));
    }),new LinearLayout.LayoutParams(0,dp(48),1));
    if(DeviceProfile.eink(this))topIcons.addView(new IconButton(this,EinkStyle.REFRESH_ICON,"Làm mới màn",()->EinkStyle.flash(this)),new LinearLayout.LayoutParams(0,dp(48),1));
    else topIcons.addView(new IconButton(this,15,"Menu đọc",this::readerMenu),new LinearLayout.LayoutParams(0,dp(48),1));
    squareTools(topIcons);
    for(int j=0;j<topIcons.getChildCount();j++)toolCell(topIcons.getChildAt(j));topBar.addView(topIcons);edgeLine(topBar,true);

    FrameLayout readerFrame = new FrameLayout(this);

    ServerBridge.activeBook=bid;
    nativeReader=new NativeReader(this,store.dir(cid),new NativeReader.Listener(){
      private int persisted=Integer.MIN_VALUE;private float persistedFraction;private boolean completed;private int shownPage=-1;
      public void position(int p,float f,int page,int count){
        if(isFinishing()||isDestroyed()||!bid.equals(bookId)||!cid.equals(chapterId))return;
        if(page!=shownPage){if(shownPage>=0)pageTurned();shownPage=page;}
        lastPos=p;lastFraction=f;
        final boolean finalPage=page==count-1;
        boolean changed=persisted!=p||Float.compare(persistedFraction,f)!=0||(!completed&&finalPage);
        persisted=p;persistedFraction=f;boolean finish=!completed&&finalPage;completed|=finalPage;
        if(changed)queueReaderSave(()->{
          if(store.ignoredForReading(c))return;
          store.position(bid,cid,p,f);
          if(finish){store.completeThrough(bid,cid);
            if(store.unread(bid)==0)ReadSync.publish(MainActivity.this,bid,store.queued(bid)?(ReadSync.connected(MainActivity.this)?"QUEUED":"WAIT_NETWORK"):(store.remoteReadEligible(bid)?"NO_BUTTON":"LOCAL_ONLY"),"final_page");ReadSync.kick(MainActivity.this,"final_page");
          }
        },finish);
        if(title!=null)title.setText(c.title+" · "+(page+1)+"/"+count);
        if(!readerReady){readerReady=true;io.execute(()->{OperationTrace.Span housekeeping=OperationTrace.begin("read.housekeep");try{
          store.prune(store.book(bid));
          if(!bid.equals("demo")&&store.needsReadingDownload(bid))runOnUiThread(()->{
            if(bid.equals(bookId)&&cid.equals(chapterId)&&nativeReader!=null)startDownloads(bid,Repository.MODE_READER_NEXT);
          });
        }finally{OperationTrace.end(housekeeping,"closed",0);}});}
      }
      public void chapter(int dir){if(readerReady)saveThen(()->adjacent(dir));}
      public void boundary(int dir){
        if(!readerReady)return;
        final List<Store.Chapter>[] available=new List[]{null};
        task("Đang chuyển chương…",()->{available[0]=store.chapters(bid);return null;},()->{
          if(!bid.equals(bookId)||!cid.equals(chapterId))return;
          boolean found=false;for(Store.Chapter ch:available[0])if(ch.id.equals(cid)){found=true;break;}
          if(dir>0&&found&&store.adjacentIndex(available[0],cid,1)<0)loadNextChapter();else showBoundaryPrompt(dir);
        });

      }
      public void toolbar(){
        int vis=isToolbarVisible()?View.GONE:View.VISIBLE;
        if(bar!=null)bar.setVisibility(vis);
        if(topBar!=null)topBar.setVisibility(vis);
      }
      public void dismissToolbar(){
        hideToolbar();
      }
    });

    if (pendingOpenAtEnd) {
      nativeReader.setOpenAtEnd(true);
      pendingOpenAtEnd = false;
    }

    nativeReader.setTitles(b.title, c.title);
    nativeReader.setSyncStatus(Repository.isSyncing, Repository.syncPct);
    nativeReader.setTouchLocked(touchLocked);
    // nativeReader fills 100% of readerFrame
    readerFrame.addView(nativeReader, new FrameLayout.LayoutParams(-1, -1));

    // boundaryPrompt centered card
    boundaryPrompt = new LinearLayout(this);
    boundaryPrompt.setOrientation(LinearLayout.VERTICAL);
    boundaryPrompt.setGravity(Gravity.CENTER);
    boundaryPrompt.setVisibility(View.GONE);
    FrameLayout.LayoutParams lpPrompt = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
    lpPrompt.setMargins(dp(16), 0, dp(16), 0);
    readerFrame.addView(boundaryPrompt, lpPrompt);

    // topBar floats at the top
    topBar.setVisibility(View.GONE);
    readerFrame.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

    // bar (bottom bar) floats at the bottom
    bar=new LinearLayout(this);bar.setOrientation(0);bar.setBackgroundColor(Color.WHITE);
    String[] labels={"Trang chủ","Trước","Mục lục","Tiếp","Chữ","Thoát"};
    Runnable[] actions={
      ()->saveThen(()->{leaveReader();library();}),
      ()->saveThen(()->adjacent(-1)),
      ()->{navStack.push(()->showReader(bid,cid));contents(b);},
      ()->saveThen(()->adjacent(1)),
      this::readingSettings,
      this::exitApp
    };
    int[] iconKinds = {0, 4, 1, 5, 3, 6};
    for(int n=0;n<labels.length;n++)bar.addView(new IconButton(this,iconKinds[n],labels[n],actions[n]),new LinearLayout.LayoutParams(0,-2,1));
    squareTools(bar);
    for(int j=0;j<bar.getChildCount();j++)toolCell(bar.getChildAt(j));edgeLine(bar,false);bar.setVisibility(View.GONE);
    readerFrame.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

    root.addView(readerFrame, new LinearLayout.LayoutParams(-1, -1));
    try{applyReaderStyle();nativeReader.prepared(prepared,pos,fraction);}catch(Exception e){message(e.getMessage());}
  }

  private void saveThen(Runnable next){if(nativeReader!=null)nativeReader.checkpoint();flushReaderSave();if(nativeReader!=null&&readerReady){final String bid=bookId,cid=chapterId;final int p=lastPos;final float f=lastFraction;queueReaderSave(()->store.position(bid,cid,p,f),true);}next.run();}

  private void adjacent(int delta) {
    final String bid=bookId,cid=chapterId;final String[] next={""};
    task("Đang chuyển chương…",()->{List<Store.Chapter> chapters=store.chapters(bid);int target=store.adjacentIndex(chapters,cid,delta);if(target>=0)next[0]=chapters.get(target).id;return null;},()->{
      if(!bid.equals(bookId)||!cid.equals(chapterId))return;
      if(!next[0].isEmpty()){if(delta<0&&DeviceProfile.eink(this))pendingOpenAtEnd=true;saveThen(()->openChapter(bid,next[0]));}
      else if(delta>0)loadNextChapter();else Toast.makeText(this,"Đây là chương đầu",Toast.LENGTH_SHORT).show();
    });
  }

  private volatile boolean checkingNextChapter;
  private void loadNextChapter(){
    if(checkingNextChapter)return;
    if(!ReadSync.connected(this)){if(nativeReader!=null)nativeReader.setNotice("Đang chờ mạng · Giữ tại chương hiện tại");return;}
    final String bid=bookId,cid=chapterId;checkingNextChapter=true;
    if(nativeReader!=null)nativeReader.setNotice("Đang load chương mới…");
    final String[] next={""};final boolean[] queued={false};
    task("Đang kiểm tra chương mới…",()->{try{Repository.refreshForReading(this,store.book(bid));List<Store.Chapter> chapters=store.chapters(bid);int index=store.adjacentIndex(chapters,cid,1);if(index>=0)next[0]=chapters.get(index).id;queued[0]=store.queued(bid);return null;}catch(Exception error){runOnUiThread(()->{if(bid.equals(bookId)&&cid.equals(chapterId)&&nativeReader!=null)nativeReader.setNotice("Chưa tải được chương mới · Giữ chương hiện tại");});throw error;}finally{checkingNextChapter=false;}},()->{
      if(!bid.equals(bookId)||!cid.equals(chapterId))return;
      if(!next[0].isEmpty())openChapter(bid,next[0]);
      else if(nativeReader!=null)nativeReader.setNotice(queued[0]?"Đã đọc hết · Đang chờ gửi HAKO":"Đã đến chương mới nhất");
    });
  }

  private String readerQuery="";private int readerMatch=-1;private NativeReader searchOwner;
  private void searchInChapter(){if(nativeReader==null)return;final NativeReader owner=nativeReader;if(searchOwner!=owner){readerMatch=-1;searchOwner=owner;}LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(12),dp(8),dp(12),dp(8));box.addView(BookUi.text(this,"Chỉ tìm trong chương đang mở; không tải thêm chương.",14,false));EditText query=new EditText(this);query.setSingleLine(true);query.setHint("Nội dung cần tìm");query.setText(readerQuery);box.addView(query);TextView feedback=BookUi.text(this,"",14,false);box.addView(feedback);box.addView(button("Tìm tiếp",()->{if(nativeReader!=owner)return;String value=query.getText().toString().trim();if(value.isEmpty()){feedback.setText("Nhập nội dung cần tìm");return;}if(!value.equals(readerQuery)){readerQuery=value;readerMatch=-1;}int found=owner.findText(value,readerMatch+1);if(found<0&&readerMatch>=0)found=owner.findText(value,0);readerMatch=found;feedback.setText(found<0?"Không tìm thấy trong chương này":"Đã tới kết quả · Đóng để đọc");}));settingsDialog=fullScreenPanel("Tìm trong chương",box,null);}
  private void bookmarks() {saveThen(()->{
    final java.util.concurrent.Future<?> checkpoint=lastReaderSave;final String bid=bookId,cid=chapterId,key="marks-"+bid;final int pos=lastPos;final float fraction=lastFraction;
    JSONArray loaded;try{loaded=new JSONArray(prefs.getString(key,"[]"));}catch(Exception error){loaded=new JSONArray();}final JSONArray marks=loaded;
    String[] labels=new String[marks.length()+1];labels[0]="+ Lưu đoạn đang đọc";
    for(int n=0;n<marks.length();n++){JSONObject m=marks.optJSONObject(n);labels[n+1]=m==null?"Đánh dấu không hợp lệ":m.optString("title")+" · đoạn "+(m.optInt("pos")+1);}
    new ReaderDialogBuilder(this).setTitle("Đánh dấu trên máy").setItems(labels,(dialog,w)->{
      if(!bid.equals(bookId)||!cid.equals(chapterId))return;
      if(w==0)taskOp("bookmark.save","Đang lưu đánh dấu…",()->{Store.Chapter ch=store.chapter(bid,cid);if(ch==null)throw new IOException("Chương không còn trong mục lục");JSONObject m=new JSONObject();m.put("id",java.util.UUID.randomUUID().toString());m.put("chapter",cid);m.put("pos",pos);m.put("fraction",fraction);m.put("title",ch.title);marks.put(m);if(!prefs.edit().putString(key,marks.toString()).commit())throw new IOException("Không lưu được đánh dấu");ServerBridge.bookmark(this,bid,m,false);return null;},()->showActionFeedback("Đã lưu đánh dấu"));
      else {JSONObject m=marks.optJSONObject(w-1);if(m==null)return;String target=m.optString("chapter");taskOp("bookmark.open","Đang mở đánh dấu…",()->{if(checkpoint!=null)checkpoint.get();store.position(bid,target,m.optInt("pos"),(float)m.optDouble("fraction"));return null;},()->openChapter(bid,target));}
    }).setNeutralButton("Xóa đánh dấu…",(d,w)->removeBookmark(key,marks)).setNegativeButton("Đóng",null).show();
  });}

  private void removeBookmark(String key, JSONArray marks) {
    if (marks.length() == 0) return;
    String[] names = new String[marks.length()];
    for (int i = 0; i < names.length; i++)
      names[i] =
          marks.optJSONObject(i).optString("title")
              + " · đoạn "
              + (marks.optJSONObject(i).optInt("pos") + 1);
    new ReaderDialogBuilder(this)
        .setTitle("Chọn đánh dấu muốn xóa")
        .setItems(
            names,
            (d, w) -> {
              JSONObject removed=marks.optJSONObject(w);if(removed!=null)ServerBridge.bookmark(this,key.substring(6),removed,true);
              marks.remove(w);
              prefs.edit().putString(key, marks.toString()).apply();
              Toast.makeText(this, "Đã xóa đánh dấu trên máy", Toast.LENGTH_SHORT).show();
            })
        .setNegativeButton("Hủy", null)
        .show();
  }

  private void browse(String url) {
    if(settingsDialog!=null){settingsDialog.dismiss();settingsDialog=null;}
    Repository.cancel.set(true);GeckoClient.authenticating=true;leaveReader();
    new Thread(()->{GeckoClient.release();runOnUiThread(()->{if(!isFinishing())startActivityForResult(new Intent(this,DeviceProfile.eink(MainActivity.this)?GeckoBrowserActivity.class:SystemBrowserActivity.class).putExtra("url",url).putExtra("origin",HakoParser.ORIGIN),91);else GeckoClient.authenticating=false;});},"Hako login handoff").start();
  }

  private String readerFont(){int n=prefs.getInt("font2",0);return n==1?"DejaVu,serif":n==2?"sans-serif":n==3?"ReaderCustom,serif":"Tinos,serif";}
  private void applyOrigin(String raw,boolean verify){
    final String origin;try{origin=HakoParser.sanitizeOrigin(raw);}catch(Exception error){message("Tên miền HTTPS không hợp lệ.");return;}
    taskOp("settings.domain","Đang áp dụng tên miền…",()->{
      if(Repository.busy.get())throw new IOException("Đang có tác vụ HAKO. Tạm dừng tác vụ rồi đổi tên miền.");
      Repository.init(this);
      if(verify){try{String html=Repository.pageAt(origin,origin);if(!html.contains("Light Novel")&&!html.contains("HAKO"))throw new IOException("Không nhận diện HAKO. Có thể chọn Lưu và mở xác minh để kiểm tra trực tiếp.");}finally{GeckoClient.release();}}
      if(!Repository.busy.compareAndSet(false,true))throw new IOException("Tác vụ HAKO vừa bắt đầu. Tạm dừng rồi thử lại.");
      try{prefs.edit().putString("pending_origin",origin).commit();store.rebase(origin);LibraryState.refresh(this);}finally{Repository.busy.set(false);synchronized(Repository.busy){Repository.busy.notifyAll();}ReadSync.ownerReleased(this,"domain_applied");}
      return null;
    },()->{readyLibrary=LibraryState.peek();if(verify)message("Đã lưu tên miền. Mở Tài khoản để đăng nhập nếu cần.");else browse(origin+"/login");});
  }
  private void domain(){EditText input=new EditText(this);input.setSingleLine(true);input.setText(HakoParser.ORIGIN);new ReaderDialogBuilder(this).setTitle("Tên miền HAKO HTTPS").setMessage("Giữ miền hiện tại nếu vẫn dùng được. Nếu cần đăng nhập ở miền khác, lưu và mở xác minh trực tiếp; không cần miền cũ hoạt động.").setView(input).setPositiveButton("Kiểm tra và lưu",(d,w)->applyOrigin(input.getText().toString(),true)).setNeutralButton("Lưu và mở xác minh",(d,w)->applyOrigin(input.getText().toString(),false)).setNegativeButton("Hủy",null).show();}
  private void webViewInfo(){
    android.content.pm.PackageInfo provider=WebView.getCurrentWebViewPackage();
    String info="Nguồn trực tiếp: "+(DeviceProfile.eink(MainActivity.this)?"GeckoView":"Android System WebView")+" · "+appVersion()+"\nWebView hệ thống:\n"+
      "Gói: "+(provider==null?"Không xác định":provider.packageName)+"\n"+
      "Phiên bản: "+(provider==null?"Không xác định":provider.versionName)+"\n\n"+
      "Thiết bị: "+Build.MANUFACTURER+" "+Build.MODEL+"\n"+
      "Android: "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")\n"+
      "CPU hỗ trợ: "+android.text.TextUtils.join(", ",Build.SUPPORTED_ABIS)+"\n"+
      "CPU 32-bit: "+android.text.TextUtils.join(", ",Build.SUPPORTED_32_BIT_ABIS)+"\n"+
      "CPU 64-bit: "+android.text.TextUtils.join(", ",Build.SUPPORTED_64_BIT_ABIS);
    new ReaderDialogBuilder(this).setTitle("Thông tin WebView & thiết bị").setMessage(info)
      .setPositiveButton("Đóng",null).setNeutralButton("Sao chép",(d,w)->{
        android.content.ClipboardManager clip=getSystemService(android.content.ClipboardManager.class);
        clip.setPrimaryClip(ClipData.newPlainText("WebView & thiết bị",info));
      }).show();
  }
  private final java.util.concurrent.ExecutorService reportIo=java.util.concurrent.Executors.newSingleThreadExecutor();
  private boolean reportWorking;
  private void saveReport(boolean send){
    if(reportWorking){message("Báo cáo đang được xử lý. Bạn vẫn có thể đọc truyện.");return;}
    reportWorking=true;Toast.makeText(this,"Đang lưu báo cáo trên máy…",Toast.LENGTH_SHORT).show();
    reportIo.execute(()->{OperationTrace.Span operation=OperationTrace.begin(send?"report.send":"report.save");String result;boolean saved=false;try{
      ReportJob.installBundled(this);File file=Diagnostics.queue(this);saved=true;
      getSharedPreferences("diagnostics",0).edit().putString("manualReport",file.getName()).apply();
      result=send?ReportJob.deliver(this):"Đã lưu báo cáo trên máy · Không gửi email";
    }catch(Exception error){Diagnostics.failure("report.manual",error);result=(saved?"Đã lưu · Chưa gửi được":"Không lưu được báo cáo")+" ("+error.getClass().getSimpleName()+")";}
    OperationTrace.end(operation,result.startsWith("Đã gửi")?"sent":saved?"saved_only":"failed",0);final String notice=result;getSharedPreferences("diagnostics",0).edit().putString("status",notice).apply();runOnUiThread(()->{reportWorking=false;if(!isFinishing()&&!isDestroyed())message(notice);});});
  }
  private void reportDialog(){
    String status=getSharedPreferences("diagnostics",0).getString("status",ReportJob.configured(this)?"Sẵn sàng gửi qua Wi-Fi":"Chưa thiết lập dịch vụ email");
    LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(16),dp(8),dp(16),dp(8));box.addView(text(status,14));CheckBox logging=check("Thu thập log chẩn đoán",Diagnostics.measuring());logging.setOnCheckedChangeListener((v,on)->Diagnostics.setMeasuring(on));box.addView(logging);box.addView(button("Xóa log đã lưu",()->{Diagnostics.clear(this);message("Đã xóa log chẩn đoán");}));box.addView(button("Chi tiết hoạt động",this::updateDetails));
    new ReaderDialogBuilder(this).setTitle("Báo cáo hoạt động").setView(box).setPositiveButton("Gửi ngay",(d,w)->saveReport(true))
      .setNeutralButton("Lưu trên máy",(d,w)->saveReport(false)).setNegativeButton("Tùy chọn",(d,w)->new ReaderDialogBuilder(this).setItems(new String[]{"Xem số đo","Thiết lập gửi email","Đóng"},(a,n)->{
      if(n==0)reportIo.execute(()->{try{String summary=Diagnostics.summary(this);runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())message(summary);});}catch(Exception error){runOnUiThread(()->message("Không mở được số đo"));}});
      if(n==1)reportSettings();
    }).show()).show();
  }
  private void optionalPicker(Intent intent,int request){try{startActivityForResult(intent,request);}catch(android.content.ActivityNotFoundException unavailable){Diagnostics.failure("picker.unavailable",unavailable);message("S4 không có trình chọn tệp. Báo cáo có thể lưu bằng nút Lưu trên máy; bản riêng đã có sẵn cấu hình email.");}}
  private void reportSettings(){
    android.content.SharedPreferences p=getSharedPreferences("diagnostics",0);LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(12),dp(8),dp(12),0);
    box.addView(text("Nhập địa chỉ và mã kết nối từ dịch vụ Apps Script đã triển khai.",12));
    EditText url=new EditText(this);url.setHint("Địa chỉ Apps Script /exec");url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);url.setText(p.getString("endpoint",""));box.addView(url);
    EditText token=new EditText(this);token.setHint("Mã kết nối");token.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);token.setText(p.getString("token",""));box.addView(token);
    box.addView(text("Chỉ gửi khi bạn bấm Gửi ngay. Có thể bật / tắt thu thập log tại nút Báo cáo.",12));
    AlertDialog dialog=new ReaderDialogBuilder(this).setTitle("Thiết lập báo cáo").setView(box).setPositiveButton("Lưu",null).setNeutralButton("Nhập tệp",(d,w)->optionalPicker(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE),94)).setNegativeButton("Đóng",null).create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String endpoint=url.getText().toString().trim(),key=token.getText().toString().trim();if(!endpoint.isEmpty()&&(!ReportJob.validEndpoint(endpoint)||key.length()<16)){url.setError("Cần địa chỉ Apps Script /exec hợp lệ và mã kết nối ít nhất 16 ký tự");return;}p.edit().putString("endpoint",endpoint).putString("token",key).putBoolean("auto",false).apply();if(endpoint.isEmpty())getSystemService(android.app.job.JobScheduler.class).cancel(43);dialog.dismiss();Toast.makeText(this,"Đã lưu thiết lập báo cáo",Toast.LENGTH_SHORT).show();}));dialog.show();
  }

  private void updateDetails(){
    LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(10),dp(8),dp(10),dp(8));
    TextView report=text(UpdateReport.text(this),12);report.setTextIsSelectable(true);box.addView(report);
    ScrollView scroll=profileScroll();scroll.addView(box);
    new ReaderDialogBuilder(this).setTitle("Chi tiết cập nhật").setView(scroll).setPositiveButton("Đóng",null).setNeutralButton("Xuất báo cáo",(d,w)->{reportExportPending=true;optionalPicker(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE,"Hako-bao-cao-cap-nhat.txt"),92);}).setNegativeButton("Làm mới",(d,w)->updateDetails()).show();
  }
  private void requestFullShelf(int mode){Repository.requestShelfScan(mode);startDownloads("",Repository.MODE_SYNC_LIBRARY);}
  private Button homeSourceBadge;
  private ScrollView profileScroll(){return DeviceProfile.eink(this)?new EinkScrollView(this):new ScrollView(this);}
  private ScrollView settingsScroll;private SettingsPages settingsPager;
  private void snapSettingsScroll(ScrollView scroll,boolean forward){if(scroll instanceof EinkScrollView){((EinkScrollView)scroll).turn(forward?1:-1);return;}if(scroll.getChildCount()==0||scroll.getHeight()<=0)return;View content=scroll.getChildAt(0);int y=scroll.getScrollY(),viewport=scroll.getHeight()-scroll.getPaddingTop()-scroll.getPaddingBottom(),target=forward?y+viewport:y-viewport,best=forward?y:0;if(content instanceof android.view.ViewGroup){android.view.ViewGroup rows=(android.view.ViewGroup)content;if(forward){for(int n=0;n<rows.getChildCount();n++){int top=rows.getChildAt(n).getTop();if(top>y&&top<=target)best=top;}}else{best=Math.max(0,target);for(int n=0;n<rows.getChildCount();n++){int top=rows.getChildAt(n).getTop();if(top>=Math.max(0,target)&&top<y){best=top;break;}}}}else best=Math.max(0,target);int max=Math.max(0,content.getHeight()+scroll.getPaddingTop()+scroll.getPaddingBottom()-scroll.getHeight());if(forward&&best==y)best=Math.min(max,target);scroll.scrollTo(0,Math.min(max,Math.max(0,best)));}
  private boolean settingsVolume(int key,KeyEvent event){if(key!=KeyEvent.KEYCODE_VOLUME_UP&&key!=KeyEvent.KEYCODE_VOLUME_DOWN)return false;if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){if(settingsPager!=null)settingsPager.turn(key==KeyEvent.KEYCODE_VOLUME_DOWN?1:-1);else if(settingsScroll!=null)snapSettingsScroll(settingsScroll,key==KeyEvent.KEYCODE_VOLUME_DOWN);}return true;}
  private void stepChange(SeekBar model,int amount){OperationTrace.Span trace=OperationTrace.begin(String.valueOf(model.getContentDescription()));try{model.setProgress(model.getProgress()+amount);}finally{OperationTrace.end(trace,"ok",0);}}
  private SeekBar stepControl(LinearLayout box,int max,int value){
    SeekBar model=new SeekBar(this);model.setMax(max);model.setProgress(value);LinearLayout group=new LinearLayout(this);group.setOrientation(1);
    TextView label=null;if(box.getChildCount()>0&&box.getChildAt(box.getChildCount()-1) instanceof TextView){label=(TextView)box.getChildAt(box.getChildCount()-1);box.removeView(label);label.setTextSize(14);label.setPadding(0,0,0,0);group.addView(label,new LinearLayout.LayoutParams(-1,-2));}
    LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);Button minus=button("−",()->stepChange(model,-1)),plus=button("+",()->stepChange(model,1));TextView hint=BookUi.text(this,"",15,true);model.setTag(hint);hint.setGravity(Gravity.CENTER);row.addView(minus,new LinearLayout.LayoutParams(dp(48),dp(48)));row.addView(hint,new LinearLayout.LayoutParams(0,-2,1));row.addView(plus,new LinearLayout.LayoutParams(dp(48),dp(48)));group.addView(row);box.addView(group,new LinearLayout.LayoutParams(-1,-2));return model;
  }
  private void readingSettings(){
    LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(8),0,dp(8),dp(8));
    box.addView(text("Phím âm lượng: lên / xuống. Nút − / +: chỉnh thông số.",12));
    box.addView(text("Phông chữ (bấm đổi trực tiếp):",14));
    String[] fontNames={"Tinos","DejaVu Serif","Liberation Serif","Liberation Sans","Không chân hệ thống","Font tự nhập"};final int[] fontChoice={Math.max(0,Math.min(5,prefs.getInt("font2",2)))};Button fontSelect=button("Phông: "+fontNames[fontChoice[0]]+" ⇅",()->{});box.addView(fontSelect);
    TextView preview=text("Tiếng Việt: Nguyễn, quyển, tưởng, khuỷu — ă â ê ô ơ ư đ",18);preview.setMaxLines(2);preview.setPadding(dp(4),dp(4),dp(4),dp(4));box.addView(preview);
    TextView sizeLabel=text("Cỡ chữ",14);box.addView(sizeLabel);SeekBar size=stepControl(box,44,Math.round((prefs.getFloat("size2",22f)-12)*2));
    TextView lineLabel=text("Giãn dòng trong đoạn",14);box.addView(lineLabel);
    SeekBar line=stepControl(box,16,Math.round((prefs.getFloat("line",1.30f)-0.70f)/0.05f));
    TextView paraLabel=text("Khoảng cách giữa các đoạn",14);box.addView(paraLabel);
    SeekBar para=stepControl(box,10,prefs.getInt("paraSpaceDp",8)/2);
    TextView indentLabel=text("Thụt đầu dòng mỗi đoạn",14);box.addView(indentLabel);
    SeekBar indent=stepControl(box,10,prefs.getInt("indentDp",9)/3);
    TextView marginLabel=text("Lề mép màn hình",14);box.addView(marginLabel);SeekBar margin=stepControl(box,28,prefs.getInt("margin",5));
    CheckBox bold=check("Nét đậm (thử trên màn E Ink)",prefs.getInt("weight",400)>400);box.addView(bold);
    final android.graphics.Typeface[] fontCache=new android.graphics.Typeface[6];
    Runnable update=()->{
      float fs=12+size.getProgress()/2f;
      float ls=Math.round((0.70f+line.getProgress()*0.05f)*100f)/100f;
      int pDp=para.getProgress()*2;
      int iDp=indent.getProgress()*3;
      sizeLabel.setText("Cỡ chữ");
      lineLabel.setText("Giãn dòng");
      paraLabel.setText("Khoảng cách đoạn");
      indentLabel.setText("Thụt đầu dòng");
      marginLabel.setText("Lề mép màn hình");
      ((TextView)size.getTag()).setText(fs+" sp");((TextView)line.getTag()).setText(String.format(java.util.Locale.US,"%.2fx",ls));((TextView)para.getTag()).setText(pDp+" dp");((TextView)indent.getTag()).setText(iDp+" dp");((TextView)margin.getTag()).setText(margin.getProgress()+" dp");
      preview.setTextSize(fs);
      try{int n=fontChoice[0];android.graphics.Typeface tf=fontCache[n];if(tf==null)tf=n==0?android.graphics.Typeface.createFromAsset(getAssets(),"Tinos.ttf"):n==1?android.graphics.Typeface.createFromAsset(getAssets(),"DejaVu.ttf"):n==2?android.graphics.Typeface.createFromAsset(getAssets(),"LiberationSerif.ttf"):n==3?android.graphics.Typeface.createFromAsset(getAssets(),"LiberationSans.ttf"):n==4?android.graphics.Typeface.SANS_SERIF:android.graphics.Typeface.createFromFile(new File(getFilesDir(),"reader-font.ttf"));fontCache[n]=tf;preview.setTypeface(tf,bold.isChecked()?1:0);}catch(Exception e){preview.setTypeface(android.graphics.Typeface.SERIF);}
    };
    SeekBar.OnSeekBarChangeListener listener=new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){update.run();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}};
    size.setOnSeekBarChangeListener(listener);line.setOnSeekBarChangeListener(listener);para.setOnSeekBarChangeListener(listener);indent.setOnSeekBarChangeListener(listener);margin.setOnSeekBarChangeListener(listener);
    fontSelect.setOnClickListener(v->{fontChoice[0]=(fontChoice[0]+1)%fontNames.length;fontSelect.setText("Phông: "+fontNames[fontChoice[0]]+" ⇅");update.run();});
    size.setContentDescription("settings.size");line.setContentDescription("settings.line");para.setContentDescription("settings.paragraph");indent.setContentDescription("settings.indent");margin.setContentDescription("settings.margin");
    bold.setOnCheckedChangeListener((a,b)->update.run());update.run();
    box.addView(text("Thao tác đọc",18));
    boolean phone=!DeviceProfile.eink(this);String[] readingModes={"Lật từng trang","Cuộn dọc liên tục"};final int[] selectedMode={phone&&prefs.getBoolean("reader_scroll",false)?1:0};Button readMode=button("Kiểu đọc: "+readingModes[selectedMode[0]],()->{});readMode.setOnClickListener(v->{selectedMode[0]=1-selectedMode[0];readMode.setText("Kiểu đọc: "+readingModes[selectedMode[0]]);});if(phone)box.addView(readMode);
    CheckBox swipes=check("Vuốt ngang: lật trang; khi cuộn, vuốt phải sang chương tiếp",prefs.getBoolean("reader_swipes",true));if(phone)box.addView(swipes);
    CheckBox volume=check("Phím âm lượng chuyển trang",prefs.getBoolean("reader_volume",true));if(phone)box.addView(volume);
    CheckBox taps=check("Chạm trên/dưới để lật trang",prefs.getBoolean("taps",true));box.addView(taps);CheckBox touchLockBox=check("Khóa cảm ứng khi đọc (chống chạm túi, chỉ mở bằng phím cứng)",prefs.getBoolean("touch_lock",false));box.addView(touchLockBox);
    final int[] refreshSteps={0,5,10,20};int savedRefresh=prefs.getInt("eink_refresh_pages",10);final int[] refreshChoice={2};for(int n=0;n<refreshSteps.length;n++)if(refreshSteps[n]==savedRefresh)refreshChoice[0]=n;
    Button refreshRow=button(refreshLabel(refreshSteps[refreshChoice[0]]),()->{});refreshRow.setOnClickListener(v->{refreshChoice[0]=(refreshChoice[0]+1)%refreshSteps.length;refreshRow.setText(refreshLabel(refreshSteps[refreshChoice[0]]));});
    if(!phone){box.addView(refreshRow);}
    importedFontDraft=()->{fontChoice[0]=5;fontSelect.setText("Phông: "+fontNames[5]+" ⇅");fontCache[5]=null;update.run();};
    box.addView(button("Nhập font TTF / OTF",()->{fontImportPanel=settingsDialog;optionalPicker(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),88);}));

    for(int item=0;item<box.getChildCount();item++){View child=box.getChildAt(item);LinearLayout.LayoutParams space=new LinearLayout.LayoutParams(-1,-2);space.setMargins(0,dp(3),0,dp(3));child.setLayoutParams(space);}
    ScrollView scroll=profileScroll();scroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);scroll.setFocusable(false);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(true);scroll.addView(box);settingsScroll=scroll;scroll.setPadding(0,dp(4),0,dp(8));
    View settingContent=scroll;settingsPager=null;if(DeviceProfile.eink(this)){scroll.removeView(box);settingsPager=new SettingsPages(this,box);settingContent=settingsPager;}
    settingsDialog = fullScreenPanel("Hiển thị & thao tác đọc",settingContent,()->{OperationTrace.Span trace=OperationTrace.begin("settings.apply");try{
      if(fontChoice[0]==5&&!new File(getFilesDir(),"reader-font.ttf").isFile()){message("Chưa nhập font. Đang giữ lựa chọn cũ.");return;}
      float ls=Math.round((0.70f+line.getProgress()*0.05f)*100f)/100f;
      int pDp=para.getProgress()*2;
      int iDp=indent.getProgress()*3;
      prefs.edit().putInt("font2",fontChoice[0]).putFloat("size2",12+size.getProgress()/2f).putFloat("line",ls).putInt("paraSpaceDp",pDp).putInt("indentDp",iDp).putInt("margin",margin.getProgress()).putInt("weight",bold.isChecked()?700:400).putBoolean("reader_scroll",phone&&selectedMode[0]==1).putBoolean("reader_swipes",swipes.isChecked()).putBoolean("reader_volume",volume.isChecked()).putBoolean("taps",taps.isChecked()).putBoolean("touch_lock",touchLockBox.isChecked()).apply();if(!phone)prefs.edit().putInt("eink_refresh_pages",refreshSteps[refreshChoice[0]]).apply();touchLocked=touchLockBox.isChecked();if(nativeReader!=null)nativeReader.setTouchLocked(touchLocked);Repository.pocketPaused=touchLocked;if(touchLocked){hideToolbar();hideBoundaryPrompt();}
      if(nativeReader!=null)applyReaderStyle();
    }finally{OperationTrace.end(trace,"complete",0);}});settingsDialog.setOnKeyListener((dialog,key,event)->settingsVolume(key,event));
  }

  private static String refreshLabel(int pages){return "Tự làm mới màn sau: "+(pages==0?"Tắt":pages+" trang");}
  private volatile boolean transferWorking;
  private void transferDialog(){String path;try{path=DataTransfer.archive(this).getAbsolutePath();}catch(Exception error){message(error.getMessage());return;}new ReaderDialogBuilder(this).setTitle("Sao lưu / chuyển thiết bị").setMessage("Database đã nằm trong bộ nhớ trong. Gói chuyển dữ liệu ở:\n"+path+"\n\nCopy Hako-transfer.zip bằng USB sang cùng thư mục trên thiết bị mới. Phiên đăng nhập HAKO không nằm trong gói; thiết bị mới cần đăng nhập lại.").setPositiveButton("Sao lưu đầy đủ",(d,w)->exportTransfer(true)).setNeutralButton("Chỉ thông tin",(d,w)->exportTransfer(false)).setNegativeButton("Nhận gói",(d,w)->new ReaderDialogBuilder(this).setTitle("Nhận trên thiết bị mới").setMessage("Chỉ dùng khi app chưa có truyện để tránh ghi đè. Bạn đã copy Hako-transfer.zip vào thư mục được hiển thị chưa?").setPositiveButton("Nhận gói",(a,b)->importTransfer()).setNegativeButton("Đóng",null).show()).show();}
  private void exportTransfer(boolean content){if(transferWorking){message("Đang xử lý gói dữ liệu");return;}transferWorking=true;final File[] file={null};taskOp("data.export","Đang sao lưu dữ liệu…",()->{try{file[0]=DataTransfer.export(this,content);return null;}finally{transferWorking=false;}},()->message("Đã tạo gói "+(content?"đầy đủ":"thông tin")+" tại:\n"+file[0].getAbsolutePath()+"\nGói có thông tin riêng; chỉ chuyển sang thiết bị của bạn."));}
  private void importTransfer(){if(transferWorking){message("Đang xử lý gói dữ liệu");return;}transferWorking=true;taskOp("data.import","Đang nhận dữ liệu…",()->{try{DataTransfer.restore(this);return null;}finally{transferWorking=false;}},()->new ReaderDialogBuilder(this).setTitle("Đã nhận dữ liệu").setMessage("Đóng app rồi mở lại để dùng dữ liệu trên thiết bị mới.").setCancelable(false).setPositiveButton("Đóng app",(d,w)->{finishAffinity();android.os.Process.killProcess(android.os.Process.myPid());}).show());}

  private CheckBox check(String label, boolean checked) {
    CheckBox c = new CheckBox(this);
    c.setText(label);
    c.setTextColor(INK);
    c.setChecked(checked);
    return c;
  }

  private android.graphics.Typeface faceCache;private String faceCacheKey="";
  private android.graphics.Typeface selectedReaderTypeface(){android.graphics.Typeface face;int choice=prefs.getInt("font2",2);String key=choice+":"+(choice==5?new File(getFilesDir(),"reader-font.ttf").lastModified():0);try{face=key.equals(faceCacheKey)&&faceCache!=null?faceCache:choice==0?android.graphics.Typeface.createFromAsset(getAssets(),"Tinos.ttf"):choice==1?android.graphics.Typeface.createFromAsset(getAssets(),"DejaVu.ttf"):choice==2?android.graphics.Typeface.createFromAsset(getAssets(),"LiberationSerif.ttf"):choice==3?android.graphics.Typeface.createFromAsset(getAssets(),"LiberationSans.ttf"):choice==4?android.graphics.Typeface.SANS_SERIF:android.graphics.Typeface.createFromFile(new File(getFilesDir(),"reader-font.ttf"));}catch(Exception e){face=android.graphics.Typeface.SERIF;}faceCache=face;faceCacheKey=key;
    face=android.graphics.Typeface.create(face,prefs.getInt("weight",400)>=700?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL);return face;
  }
  private void applyReaderStyle(){if(nativeReader==null)return;android.graphics.Typeface face=selectedReaderTypeface();
    nativeReader.style(prefs.getFloat("size2",22f),prefs.getInt("margin",5),prefs.getFloat("line",1.30f),prefs.getInt("paraSpaceDp",8),prefs.getInt("indentDp",9),face,prefs.getBoolean("taps",true));
  }

  private String appVersion(){
    try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
    catch(Exception e){return "không rõ";}
  }

  private void help() {
    new ReaderDialogBuilder(this)
        .setTitle("Hako Pocket "+appVersion())
        .setMessage(
            "Đăng nhập HAKO → Nhập kệ sách → chọn truyện → chọn chương.\n\n"
                + "✓ là chương có đủ nội dung/ảnh. ◐ là đã có chữ nhưng thiếu ảnh. Nhấn giữ truyện"
                + " để cập nhật mục lục hoặc tải riêng.\n\n"
                + "Vị trí đoạn lưu trên APK. Menu Đã bắt kịp cập nhật bộ đếm HAKO khi bạn xác nhận.\n\n"
                + "Chú thích hiển thị bằng ký hiệu ✎; bấm để xem. Chưa kiểm chứng mọi định dạng"
                + " HAKO.\n\n"
                + "Dùng nút Dừng tải để tạm dừng; lượt tải sau bỏ qua chương đã hoàn tất. Dữ liệu"
                + " nằm trong ứng dụng, sẽ mất nếu gỡ app/xóa dữ liệu.")
        .setPositiveButton("Đóng", null)
        .setNeutralButton("Đọc mẫu", (d, w) -> demo())
        .show();
  }

  private void demo() {final Store.Book[] demoBook={null};taskOp("demo.prepare","Đang chuẩn bị mẫu offline…",()->{
    store.putBook(new HakoParser.Link("demo", "Hướng dẫn Hako Pocket (offline)", ""));
    List<HakoParser.Link> ls = new ArrayList<>();
    for (int n = 1; n <= 12; n++) ls.add(new HakoParser.Link("demo-" + n, "Chương mẫu " + n, ""));
    store.catalog("demo", ls);
    try {
      for (int n = 1; n <= 12; n++) {
        StringBuilder b = new StringBuilder();
        b.append(
            "<h2>Chương mẫu "
                + n
                + "</h2><p>Đây là nội dung mẫu tự viết để thử đọc offline. Không lấy từ truyện"
                + " HAKO.</p><details><summary>✎ Chú thích mẫu</summary><p>Bấm icon để mở chú thích"
                + " ngay trong chương.</p></details>");
        for (int p = 1; p <= 24; p++)
          b.append(
              "<p id='"
                  + p
                  + "'>Đoạn "
                  + p
                  + ". Bạn có thể chạm nửa dưới màn hình để tiến, nửa trên để lùi. Vị trí này được"
                  + " lưu trên thiết bị. Đổi cỡ chữ, về thư viện rồi mở lại để thử khả năng tiếp"
                  + " tục đọc.</p>");
        Store.write(store.html("demo-" + n), b.toString());
        store.state("demo-" + n, true, "");
      }
      demoBook[0]=store.book("demo");
    } catch (Exception e) {
      throw e;
    }
    return null;},()->openBook(demoBook[0]));
  }

  protected void onActivityResult(int req, int result, Intent data) {
    super.onActivityResult(req, result, data);
    if(req==94){if(result==RESULT_OK&&data!=null&&data.getData()!=null){final Uri source=data.getData();task("Đang nhập cấu hình báo cáo…",()->{StringBuilder text=new StringBuilder();try(InputStream in=getContentResolver().openInputStream(source)){if(in==null)throw new IOException("Không mở được tệp");ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[1024];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>8192)throw new IOException("Tệp cấu hình quá lớn");bytes.write(buffer,0,n);}text.append(bytes.toString("UTF-8"));}JSONObject config=new JSONObject(text.toString());String endpoint=config.optString("endpoint","").trim(),token=config.optString("token","").trim();if(!ReportJob.validEndpoint(endpoint)||token.length()<16)throw new IOException("Cấu hình dịch vụ không hợp lệ");getSharedPreferences("diagnostics",0).edit().putString("endpoint",endpoint).putString("token",token).putBoolean("auto",false).apply();return null;},()->message("Đã nhập cấu hình. Bấm Báo cáo → Gửi ngay để thử gửi."));}return;}
    if(req==93){if(result==RESULT_OK&&data!=null&&data.getData()!=null){final Uri destination=data.getData();task("Đang lưu báo cáo…",()->{File file=Diagnostics.queue(this);try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(destination)){if(out==null)throw new IOException("Không mở được nơi lưu");byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);}return null;},()->message("Đã lưu báo cáo hoạt động."));}return;}
    if(req==92){reportExportPending=false;if(result==RESULT_OK&&data!=null&&data.getData()!=null){final Uri destination=data.getData();task("Đang lưu báo cáo…",()->{try(OutputStream out=getContentResolver().openOutputStream(destination)){if(out==null)throw new IOException("Không mở được nơi lưu");out.write(UpdateReport.text(this).getBytes("UTF-8"));}return null;},()->message("Đã lưu báo cáo cập nhật."));}return;}
    if(req==91){GeckoClient.authenticating=false;GeckoClient.release();Repository.cancel.set(false);if(result==RESULT_OK&&data!=null){
      if(HakoParser.isOrigin(data.getStringExtra("url")))prefs.edit().remove("cooldownUntil").apply();
      final Intent returned=data;
      task("Đang nhập lịch sử đọc…",()->{String effective=returned.getStringExtra("url");if(returned.getBooleanExtra("committed",false)&&effective!=null&&HakoParser.autoSiteOrigin(effective,HakoParser.ORIGIN)){String origin=HakoParser.originOf(effective);if(!origin.equals(HakoParser.ORIGIN)){prefs.edit().putString("pending_origin",origin).commit();store.rebase(origin);}}try{JSONArray list=new JSONArray(returned.getStringExtra("history"));for(int n=0;n<list.length();n++){JSONObject h=list.getJSONObject(n);String u=HakoParser.normalize(h.optString("series_url")),id=HakoParser.storyId(u),cid=HakoParser.chapterId(h.optString("chapter_url"));if(!id.isEmpty()&&!cid.isEmpty()){store.putBook(new HakoParser.Link(id,h.optString("series_title","Truyện"),u));store.importHistory(id,cid,h.optLong("read_time")*1000);}}}catch(Exception error){Diagnostics.failure("history.import",error);}ReadSync.kick(this,"auth_return");return null;},()->{if(returned.getBooleanExtra("read",false)){String u=returned.getStringExtra("url");if(u!=null&&!HakoParser.storyId(HakoParser.storyUrl(u)).isEmpty())addUrl(u);else message("Mở truyện hoặc chương trước khi chọn Đọc offline.");}});
    }return;}

    if (req == 88 && result == RESULT_OK && data != null) {
      Uri u = data.getData();
      task(
          "Đang nhập font…",
          () -> {
            File dest = new File(getFilesDir(), "reader-font.tmp");
            try {
            try (InputStream in = getContentResolver().openInputStream(u);
                FileOutputStream out = new FileOutputStream(dest)) {
              byte[] b = new byte[8192];
              int n, total = 0;
              while ((n = in.read(b)) != -1) {
                total += n;
                if (total > 8 * 1024 * 1024) throw new IOException("Font tối đa 8 MB");
                out.write(b, 0, n);
              }
            }
            android.graphics.Typeface.createFromFile(dest);
            if (!dest.renameTo(new File(getFilesDir(), "reader-font.ttf")))
              throw new IOException("Không lưu được font");
            prefs.edit().putBoolean("customFont", true).putInt("font2",5).apply();
            return null;
            }finally{if(dest.exists())dest.delete();}
          },
          () -> {
            if(fontImportPanel==settingsDialog&&settingsDialog!=null&&settingsDialog.isShowing()&&importedFontDraft!=null)importedFontDraft.run();
            applyReaderStyle();message("Đã nhập font.");
          });
    }
  }

  protected void onPause() {
    cancelLockKey();
    if(nativeReader!=null&&readerReady){final String bid=bookId,cid=chapterId;final int p=lastPos;final float f=lastFraction;queueReaderSave(()->store.position(bid,cid,p,f),true);}
    if(nativeReader!=null)nativeReader.checkpoint();flushReaderSave();ServerBridge.activeBook="";ServerBridge.kick(this);Repository.pocketPaused=true;Diagnostics.background(this);
    super.onPause();
  }

  @Override protected void onResume(){
    super.onResume();
    ServerBridge.activeBook=nativeReader==null?"":bookId;ServerBridge.kick(this);
    Repository.pocketPaused=touchLocked;Diagnostics.resumeMonitoring();
  }

  protected void onDestroy() {
    if(settingsDialog!=null)settingsDialog.dismiss();if(bookMenuDialog!=null)bookMenuDialog.dismiss();flushReaderSave();if (updates != null) unregisterReceiver(updates);
    if(powerReceiver!=null)unregisterReceiver(powerReceiver);
    if(networkCallback!=null)getSystemService(android.net.ConnectivityManager.class).unregisterNetworkCallback(networkCallback);
    libraryHandler.removeCallbacksAndMessages(null);
    libraryIo.shutdown();
    preparedIo.shutdown();viewCacheIo.shutdown();coverIo.shutdown();positionIo.shutdown();io.shutdown();webIo.shutdown();readerIo.shutdown();transferIo.shutdown();reportIo.shutdown();
    super.onDestroy();
  }

  private void hideToolbar() {
    if (bar != null) bar.setVisibility(View.GONE);
    if (topBar != null) topBar.setVisibility(View.GONE);
  }

  private void hideBoundaryPrompt() {
    caughtUpPrompt=false; caughtUpBook=null;
    if (boundaryPrompt != null) {
      boundaryPrompt.setVisibility(View.GONE);
      boundaryDir = 0;
    }
  }

  private boolean isBoundaryPromptVisible() {
    return boundaryPrompt != null && boundaryPrompt.getVisibility() == View.VISIBLE;
  }

  private void showBoundaryPrompt(int dir) {
    if (boundaryPrompt == null) return;
    hideToolbar();
    boundaryDir = dir;
    boundaryPrompt.removeAllViews();

    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setGravity(Gravity.CENTER_HORIZONTAL);
    card.setPadding(dp(18), dp(16), dp(18), dp(16));

    android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
    cardBg.setColor(Color.WHITE);
    cardBg.setStroke(dp(1), Color.BLACK);
    cardBg.setCornerRadius(dp(10));
    card.setBackground(cardBg);

    TextView titleView = text(dir > 0 ? "ĐÃ ĐỌC HẾT CHƯƠNG" : "ĐANG Ở ĐẦU CHƯƠNG", 16);
    titleView.setTypeface(UI_MEDIUM);
    titleView.setTextColor(Color.BLACK);
    titleView.setGravity(Gravity.CENTER);
    titleView.setPadding(0, 0, 0, dp(6));
    card.addView(titleView);

    String msg = dir > 0
        ? "Chuyển sang chương tiếp theo?"
        : "Quay lại chương trước?\n(Sẽ mở lại trang cuối vừa đọc)";
    TextView msgView = text(msg, 14);
    msgView.setTextColor(Color.BLACK);
    msgView.setGravity(Gravity.CENTER);
    msgView.setPadding(0, 0, 0, dp(14));
    card.addView(msgView);

    LinearLayout btnRow = new LinearLayout(this);
    btnRow.setOrientation(LinearLayout.HORIZONTAL);
    btnRow.setGravity(Gravity.CENTER);

    Button btnStay = new Button(this);
    btnStay.setText("Ở lại (Vol +)");
    btnStay.setTextSize(13);
    btnStay.setTypeface(UI_MEDIUM);
    btnStay.setTextColor(Color.BLACK);
    android.graphics.drawable.GradientDrawable btnStayBg = new android.graphics.drawable.GradientDrawable();
    btnStayBg.setColor(Color.WHITE);
    btnStayBg.setStroke(dp(1), Color.BLACK);
    btnStayBg.setCornerRadius(dp(6));
    btnStay.setBackground(btnStayBg);
    btnStay.setPadding(dp(10), dp(6), dp(10), dp(6));
    btnStay.setStateListAnimator(null); btnStay.setOnClickListener(v -> hideBoundaryPrompt());
    LinearLayout.LayoutParams lpStay = new LinearLayout.LayoutParams(0, dp(42), 1f);
    lpStay.setMargins(0, 0, dp(8), 0);
    btnRow.addView(btnStay, lpStay);

    Button btnConfirm = new Button(this);
    btnConfirm.setText(dir > 0 ? "Tiếp tục (Vol -)" : "Quay lại (Vol -)");
    btnConfirm.setTextSize(13);
    btnConfirm.setTypeface(UI_MEDIUM);
    btnConfirm.setTextColor(Color.WHITE);
    android.graphics.drawable.GradientDrawable btnConfirmBg = new android.graphics.drawable.GradientDrawable();
    btnConfirmBg.setColor(Color.BLACK);
    btnConfirmBg.setCornerRadius(dp(6));
    btnConfirm.setBackground(btnConfirmBg);
    btnConfirm.setPadding(dp(10), dp(6), dp(10), dp(6));
    btnConfirm.setStateListAnimator(null); btnConfirm.setOnClickListener(v -> {
      int d = boundaryDir;
      hideBoundaryPrompt();
      adjacent(d);
    });
    LinearLayout.LayoutParams lpConfirm = new LinearLayout.LayoutParams(0, dp(42), 1f);
    btnRow.addView(btnConfirm, lpConfirm);

    card.addView(btnRow);

    boundaryPrompt.addView(card, new LinearLayout.LayoutParams(-1, -2));
    boundaryPrompt.setVisibility(View.VISIBLE);
  }

  private boolean isToolbarVisible() {
    return (bar != null && bar.getVisibility() == View.VISIBLE)
        || (topBar != null && topBar.getVisibility() == View.VISIBLE);
  }

  private void goBack() {
    if (isBoundaryPromptVisible()) {
      hideBoundaryPrompt();
      return;
    }
    if (nativeReader != null && isToolbarVisible()) {
      hideToolbar();
      return;
    }
    if (nativeReader != null) {
      saveThen(() -> {
        leaveReader();
        if (!navStack.isEmpty()) navStack.pop().run();
        else library();
      });
      return;
    }
    if (!navStack.isEmpty()) {
      navStack.pop().run();
      return;
    }
    if (!bookId.isEmpty()) {
      bookId = "";
      bookList(true);
      return;
    }
    if (currentList != null) {
      library();
      return;
    }
    confirmExit();
  }

  private void confirmExit() {
    EinkDialog.show(
        this,
        "Thoát Hako Pocket",
        "Bạn có muốn thoát ứng dụng?",
        "Thoát",
        this::exitApp,
        "Ở lại",
        null);
  }

  @Override
  public void onBackPressed() {
    goBack();
  }

  private boolean isPageDownKey(int code){
    return code==KeyEvent.KEYCODE_VOLUME_DOWN||code==KeyEvent.KEYCODE_PAGE_DOWN||code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_RIGHT;
  }
  private boolean isPageUpKey(int code){
    return code==KeyEvent.KEYCODE_VOLUME_UP||code==KeyEvent.KEYCODE_PAGE_UP||code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_LEFT;
  }

  private final ListPaging listPaging = new ListPaging();
  private final Handler lockHandler=new Handler(Looper.getMainLooper());
  private final HoldKey lockKey=new HoldKey();
  private long lockDownTime;
  private final Runnable lockHold=()->{android.util.Log.d("HakoKeys","hold timer, locked="+touchLocked);if(lockKey.hold())toggleTouchLock();};

  private void cancelLockKey(){android.util.Log.d("HakoKeys","cancel hold");lockHandler.removeCallbacks(lockHold);lockKey.reset();}

  @Override public boolean dispatchTouchEvent(MotionEvent event) {
    if (touchLocked) return true;
    return super.dispatchTouchEvent(event);
  }

  @Override public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if(focused)EinkStyle.immersive(getWindow());
    if(!focused)cancelLockKey();
    // Touch lock (pocket): an edge swipe may still open the shade; close it at once (vendor panel lock is unusable by apps).
    if(!focused&&touchLocked&&DeviceProfile.eink(this)&&!EinkStyle.ownDialogShowing()){shadeCollapses++;EinkStyle.collapseShade(this);}
  }

  private void handleSingleKeyAction(int dir) {
    if (isBoundaryPromptVisible()) {
      if(caughtUpPrompt){
        Store.Book b=caughtUpBook; hideBoundaryPrompt();
        if(dir>0 && b!=null)submitCaughtUp(b);
        return;
      }
      if(dir>0){int direction=boundaryDir;hideBoundaryPrompt();adjacent(direction);}
      else hideBoundaryPrompt();
      return;
    }
    if (nativeReader != null) {
      hideToolbar();
      nativeReader.turn(dir);
    }
  }

  private void performPageAction(int dir){
    if(nativeReader!=null)handleSingleKeyAction(dir);
    else if(currentList!=null&&currentList.isShown()){
      if(currentList instanceof PagedBookList)((PagedBookList)currentList).turn(dir);
      else listPaging.turn(currentList,dir);
    }else if(currentScroll!=null&&currentScroll.isShown())snapSettingsScroll(currentScroll,dir>0);
  }

  @Override public boolean dispatchKeyEvent(KeyEvent event){
    int code = event.getKeyCode();
    // A persisted lock also blocks Home. Its escape key must precede list,
    // dialog and phone volume preferences, or those paths swallow the hold.
    if((touchLocked||lockKey.isPressed())&&isPageUpKey(code))return dispatchLockKey(event);
    if(nativeReader!=null&&!DeviceProfile.eink(this)&&!prefs.getBoolean("reader_volume",true)&&(code==KeyEvent.KEYCODE_VOLUME_UP||code==KeyEvent.KEYCODE_VOLUME_DOWN))return super.dispatchKeyEvent(event);
    int action = event.getAction();
    if(settingsDialog!=null&&settingsDialog.isShowing()&&settingsVolume(code,event))return true;
    if(nativeReader==null&&(code==KeyEvent.KEYCODE_VOLUME_UP||code==KeyEvent.KEYCODE_VOLUME_DOWN)){if(action==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){if(storyInformation&&currentScroll!=null&&(code==KeyEvent.KEYCODE_VOLUME_DOWN?currentScroll.canScrollVertically(1):currentList==null||currentList.getFirstVisiblePosition()==0)){snapSettingsScroll(currentScroll,code==KeyEvent.KEYCODE_VOLUME_DOWN);}else if(currentScroll!=null&&currentScroll.hasFocus()&&!storyInformation)snapSettingsScroll(currentScroll,code==KeyEvent.KEYCODE_VOLUME_DOWN);else performPageAction(code==KeyEvent.KEYCODE_VOLUME_UP?-1:1);}return true;}

    if(touchLocked && (code==KeyEvent.KEYCODE_MENU || code==KeyEvent.KEYCODE_DPAD_CENTER || code==KeyEvent.KEYCODE_ENTER))return true;

    // 1. Hardware Menu / Front Center / Enter button to open toolbar
    if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
      if (action == KeyEvent.ACTION_DOWN && nativeReader != null) {
        if (isToolbarVisible()) hideToolbar();
        else {
          if (bar != null) bar.setVisibility(View.VISIBLE);
          if (topBar != null) topBar.setVisibility(View.VISIBLE);
        }
        return true;
      }
    }

    // Hold Volume Up for 700 ms to lock/unlock; consume repeats and the final release.
    if(isPageUpKey(code)){
      return dispatchLockKey(event);
    }
    if(touchLocked && code==KeyEvent.KEYCODE_BACK)return true;

    // 3. Other page turn hardware keys (Page Up/Down, D-pad, etc.)
    boolean down = isPageDownKey(code);
    boolean up = isPageUpKey(code);
    if (down || up) {
      if (action == KeyEvent.ACTION_DOWN) {
        performPageAction(down?1:-1);
      }
      return true;
    }
    return super.dispatchKeyEvent(event);
  }
  private boolean dispatchLockKey(KeyEvent event){
    int code=event.getKeyCode(),action=event.getAction();
      android.util.Log.d("HakoKeys","code="+code+" action="+action+" repeat="+event.getRepeatCount()+" locked="+touchLocked);
      if(action==KeyEvent.ACTION_DOWN){
        if(lockKey.down()){lockDownTime=SystemClock.uptimeMillis();lockHandler.postDelayed(lockHold,700);}
      }else if(action==KeyEvent.ACTION_UP){
        lockHandler.removeCallbacks(lockHold);
        if(!event.isCanceled() && SystemClock.uptimeMillis()-lockDownTime>=700 && lockKey.hold())toggleTouchLock();
        if(lockKey.up(event.isCanceled()))performPageAction(-1);
      }
      return true;
  }
  public boolean onKeyUp(int key,KeyEvent event){if(nativeReader!=null&&(key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN))return true;return super.onKeyUp(key,event);}
  public boolean onKeyDown(int key, KeyEvent event) {
    if(nativeReader!=null){
      if(key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN) return true;
      hideToolbar();
      if(key==KeyEvent.KEYCODE_PAGE_DOWN||key==KeyEvent.KEYCODE_DPAD_RIGHT){nativeReader.turn(1);return true;}
      if(key==KeyEvent.KEYCODE_PAGE_UP||key==KeyEvent.KEYCODE_DPAD_LEFT){nativeReader.turn(-1);return true;}
    }
    return super.onKeyDown(key, event);
  }

  private final ExecutorService preparedIo=Executors.newFixedThreadPool(2),viewCacheIo=Executors.newSingleThreadExecutor(),coverIo=Executors.newFixedThreadPool(2);
  private String sourceLabel(){String mode=ServerSource.mode(this);return "Nguồn: "+(mode.equals("web")?"Hako trực tiếp":mode.equals("server")?"Chỉ server":System.currentTimeMillis()<ServerBridge.prefs(this).getLong("content_retry_after",0)?"Tự động · Hako dự phòng":"Tự động · ưu tiên server");}
  private void accountSettings(){new ReaderDialogBuilder(this).setTitle("Tài khoản Hako").setItems(new String[]{"Đăng nhập trên server","Đăng nhập Hako trực tiếp trên máy"},(d,n)->{if(n==0)startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(ServerBridge.prefs(this).getString("server","https://nanains.duckdns.org/hako"))));else browse(HakoParser.ORIGIN+"/login");}).show();}
  private void connectionSettings(){
    LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(14),dp(8),dp(14),dp(8));TextView state=text((ReadSync.connected(this)?"":"Máy đang mất mạng · ")+ServerBridge.prefs(this).getString("source_status","Chưa kiểm tra kết nối"),14);box.addView(state);
    long last=ServerBridge.prefs(this).getLong("source_last_ok",0);box.addView(text(last==0?"Chưa có kết nối server thành công":"Kết nối thành công: "+formatVnDate(last,"HH:mm dd/MM/yyyy"),13));
    String[] modes={"Tự động · ưu tiên server","Chỉ server","Hako trực tiếp"},values={"auto","server","web"};RadioGroup choices=new RadioGroup(this);for(int n=0;n<3;n++){RadioButton item=new RadioButton(this);item.setId(100+n);item.setText(modes[n]);item.setChecked(ServerSource.mode(this).equals(values[n]));choices.addView(item);}for(int n=0;n<choices.getChildCount();n++)((RadioButton)choices.getChildAt(n)).setTextSize(14);box.addView(choices);choices.setOnCheckedChangeListener((g,id)->{prefs.edit().putString("content_source",values[id-100]).apply();ServerBridge.prefs(this).edit().remove("content_retry_after").apply();});
    EditText address=new EditText(this);address.setSingleLine(true);address.setText(ServerBridge.prefs(this).getString("server","https://nanains.duckdns.org/hako"));box.addView(address);box.addView(button("Lưu địa chỉ server",()->{String value=address.getText().toString().trim();try{java.net.URI u=java.net.URI.create(value);if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null)throw new IllegalArgumentException();String previous=ServerBridge.prefs(this).getString("server","");if(!value.equals(previous)&&ServerBridge.enabled(this)){state.setText("Đổi server cần liên kết lại. Hãy ngắt liên kết trước để không gửi khóa sang nơi khác.");return;}ServerBridge.prefs(this).edit().putString("server",value.replaceAll("/+$","")).apply();state.setText("Đã lưu địa chỉ");}catch(Exception e){state.setText("Cần địa chỉ HTTPS hợp lệ");}}));
    box.addView(button("Kiểm tra kết nối",()->{state.setText("Đang kiểm tra…");preparedIo.execute(()->{String result;try{JSONObject reply=ServerSource.request(this,"GET","/v3/pocket/status",null);result="Server đã kết nối · "+reply.optString("origin");if(!reply.optString("source_problem").isEmpty())result+=" · Nguồn Hako đang lỗi / cần đăng nhập trên server";}catch(Exception e){result=ReadSync.connected(this)?"Không kết nối được server · kiểm tra địa chỉ hoặc liên kết":"Máy đang mất mạng";}final String message=result;runOnUiThread(()->state.setText(message));});}));
    box.addView(button("Tên miền Hako trực tiếp",this::domain));box.addView(button("Liên kết / trạng thái đồng bộ",()->ServerBridge.settings(this)));box.addView(text("Đổi nguồn lấy chương không tắt đồng bộ tiến độ. Nội dung đã lưu vẫn đọc được khi mất mạng.",13));View content;if(DeviceProfile.eink(this))content=new SettingsPages(this,box);else{ScrollView scroll=profileScroll();scroll.addView(box);content=scroll;}Dialog sourcePanel=fullScreenPanel("Kết nối & nguồn nội dung",content,null);settingsDialog=sourcePanel;sourcePanel.setOnDismissListener(d->{if(homeSourceBadge!=null)homeSourceBadge.setText(sourceLabel());});
  }
  private JSONObject preparedView(String url,boolean refresh)throws Exception{JSONObject data=ServerSource.view(this,url,refresh);for(int n=0;!data.has("book")&&!data.has("books")&&n<35;n++){if(data.optString("state").matches("failed|blocked"))throw new IOException("Server cần đăng nhập hoặc nguồn Hako đang lỗi");Thread.sleep(800);data=ServerSource.view(this,url,false);}if(!data.has("book")&&!data.has("books"))throw new IOException("Server đang chuẩn bị; hãy thử lại sau");PreparedViews.save(this,url,data);return data;}
  private void applyPreparedBook(JSONObject data)throws Exception{JSONObject book=data.getJSONObject("book");String bid=book.getString("id");store.putBook(new HakoParser.Link(bid,book.getString("title"),HakoParser.sharedUrl(book.getString("url"))));JSONArray chapters=data.getJSONArray("chapters");List<HakoParser.Link> links=new ArrayList<>();for(int n=0;n<chapters.length();n++){JSONObject row=chapters.getJSONObject(n);String url=HakoParser.sharedUrl(row.getString("url"));links.add(new HakoParser.Link(HakoParser.chapterId(url),row.optString("volume").isEmpty()?row.getString("title"):row.getString("volume")+" · "+row.getString("title"),url));}store.catalog(bid,links);}
  private static final int COVER_FALLBACK=0x7f0a7a01;
  private void loadCover(ImageView view,String asset,String fallback){view.setTag(COVER_FALLBACK,fallback);loadCover(view,asset==null||asset.isEmpty()?fallback:asset);}
  private byte[] coverBytes(String address)throws Exception{
    java.net.URL url=new java.net.URL(address);
    for(int hop=0;hop<4;hop++){if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null)throw new IOException("Ảnh cần HTTPS");javax.net.ssl.HttpsURLConnection connection=(javax.net.ssl.HttpsURLConnection)url.openConnection();connection.setConnectTimeout(5000);connection.setReadTimeout(8000);connection.setInstanceFollowRedirects(false);connection.setRequestProperty("Referer",HakoParser.ORIGIN+"/");try{int status=connection.getResponseCode();if(status>=300&&status<400){url=new java.net.URL(url,connection.getHeaderField("Location"));continue;}if(status!=200)throw new IOException("Ảnh chưa sẵn sàng");try(java.io.InputStream in=connection.getInputStream();java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream()){byte[] chunk=new byte[8192];int n;while((n=in.read(chunk))!=-1){if(data.size()+n>4*1024*1024)throw new IOException("Ảnh quá lớn");data.write(chunk,0,n);}return data.toByteArray();}}finally{connection.disconnect();}}
    throw new IOException("Chuyển hướng ảnh quá nhiều");
  }
  private void loadCover(ImageView target,String asset){
    if(!DeviceProfile.images(this)){target.setVisibility(View.GONE);return;}
    if(asset==null||asset.isEmpty()){target.setVisibility(View.GONE);return;}
    boolean packaged=asset.matches("[a-f0-9]{64}(?:-color|-eink)?\\.png");
    if(!packaged&&!asset.startsWith("https://")){target.setVisibility(View.GONE);return;}
    target.setVisibility(View.VISIBLE);target.setTag(asset);target.setBackgroundColor(Color.LTGRAY);
    final int screen=generation;
    coverIo.execute(()->{try{byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(asset.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder key=new StringBuilder();for(byte part:digest)key.append(String.format(java.util.Locale.ROOT,"%02x",part&255));File directory=new File(getCacheDir(),"covers"),file=new File(directory,key+".png");directory.mkdirs();
      if(!file.isFile()){byte[] bytes=packaged?ServerSource.bytes(this,"GET","/v2/images/"+asset,null,4*1024*1024):coverBytes(asset);android.graphics.BitmapFactory.Options check=new android.graphics.BitmapFactory.Options();check.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,check);if(check.outWidth<=0||check.outHeight<=0||check.outWidth>20000||check.outHeight>20000)throw new IOException("Ảnh không hợp lệ");android.util.AtomicFile atomic=new android.util.AtomicFile(file);FileOutputStream output=atomic.startWrite();try{output.write(bytes);atomic.finishWrite(output);}catch(Exception error){atomic.failWrite(output);throw error;}}
      android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();bounds.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeFile(file.getPath(),bounds);bounds.inSampleSize=1;int max=DeviceProfile.eink(this)?240:600;while(bounds.outWidth/bounds.inSampleSize>max||bounds.outHeight/bounds.inSampleSize>max*2)bounds.inSampleSize*=2;bounds.inJustDecodeBounds=false;bounds.inPreferredConfig=DeviceProfile.eink(this)?android.graphics.Bitmap.Config.RGB_565:android.graphics.Bitmap.Config.ARGB_8888;android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeFile(file.getPath(),bounds);if(bitmap==null){file.delete();throw new IOException("Không đọc được ảnh");}runOnUiThread(()->{if(screen==generation&&asset.equals(target.getTag())){target.setBackgroundColor(Color.TRANSPARENT);target.setImageBitmap(bitmap);}else bitmap.recycle();});
      File[] files=directory.listFiles((dir,name)->name.endsWith(".png"));if(files!=null){java.util.Arrays.sort(files,java.util.Comparator.comparingLong(File::lastModified));long total=0;for(File cached:files)total+=cached.length();long limit=DeviceProfile.eink(this)?8L*1024*1024:32L*1024*1024;for(int n=0;n<files.length&&(n<files.length-180||total>limit);n++)if(!files[n].equals(file)){long length=files[n].length();if(files[n].delete())total-=length;}}
    }catch(Exception unavailable){runOnUiThread(()->{if(screen==generation&&asset.equals(target.getTag())){Object fallback=target.getTag(COVER_FALLBACK);if(fallback instanceof String&&!((String)fallback).isEmpty()&&!asset.equals(fallback)){target.setTag(COVER_FALLBACK,null);loadCover(target,(String)fallback);return;}target.setContentDescription("Ảnh chưa tải được · Chạm để thử lại");target.setOnClickListener(v->loadCover(target,asset));}});}});
  }
  private String restoreOnlineUrl="";private int restoreOnlineFirst,restoreOnlineOffset;
  private String onlineParam(String url,String key,String value){android.net.Uri uri=android.net.Uri.parse(url);android.net.Uri.Builder b=uri.buildUpon().clearQuery();for(String k:uri.getQueryParameterNames())if(!k.equals(key)&&!k.equals("page"))for(String v:uri.getQueryParameters(k))b.appendQueryParameter(k,v);if(value!=null&&!value.isEmpty())b.appendQueryParameter(key,value);return b.build().toString();}
  private void onlineList(String title,String url){
    leaveReader();reset();bookId="";chapterId="";boolean eink=DeviceProfile.eink(this),search=android.net.Uri.parse(url).getPath().equals("/tim-kiem");
    final Runnable[] reload={null};
    LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.addView(new IconButton(this,4,"Quay lại",this::goBack),new LinearLayout.LayoutParams(dp(48),dp(48)));if(!eink&&!search){LinearLayout heading=new LinearLayout(this);heading.setOrientation(1);heading.addView(BookUi.text(this,title,18,true));heading.addView(BookUi.text(this,discoveryCategory(url)+("1".equals(android.net.Uri.parse(url).getQueryParameter("hoanthanh"))?" · Hoàn thành":" · Mọi trạng thái"),12,false));header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));header.addView(new IconButton(this,13,"Bộ lọc",()->discoveryFilters(title,url)),new LinearLayout.LayoutParams(dp(48),dp(48)));}else header.addView(BookUi.text(this,title,18,true),new LinearLayout.LayoutParams(0,-2,1));header.addView(new IconButton(this,8,"Làm mới danh sách",()->{if(reload[0]!=null&&discoveryOpeningGeneration!=generation)reload[0].run();}),new LinearLayout.LayoutParams(dp(48),dp(48)));addDeviceStatus(header);root.addView(header);
    if(!search){
      String selected=android.net.Uri.parse(url).getQueryParameter("sapxep");boolean newest="truyenmoi".equals(selected);
      if(eink){BookUi.Flow filters=BookUi.flow(this);filters.setPadding(dp(10),0,dp(10),0);filters.addView(button((newest?"Truyện mới":"Cập nhật")+" ▾",()->new ReaderDialogBuilder(this).setItems(new String[]{"Mới cập nhật","Truyện mới"},(d,n)->onlineList(n==0?"Mới cập nhật":"Truyện mới",onlineParam(url,"sapxep",n==0?"capnhat":"truyenmoi"))).show()));filters.addView(button(discoveryCategory(url)+" ▾",()->discoveryFilters(title,url)));root.addView(filters,new LinearLayout.LayoutParams(-1,-2));}
      else{LinearLayout tabs=new LinearLayout(this);for(int n=0;n<2;n++){final int which=n;Button tab=button(n==0?"Mới cập nhật":"Truyện mới",()->onlineList(which==0?"Mới cập nhật":"Truyện mới",onlineParam(url,"sapxep",which==0?"capnhat":"truyenmoi")));tab.setTypeface(UI_REGULAR,(newest==(n==1))?Typeface.BOLD:Typeface.NORMAL);if(newest==(n==1))tab.setTextColor(Color.rgb(24,91,69));tabs.addView(tab,new LinearLayout.LayoutParams(0,-2,1));}root.addView(tabs);}
    }
    TextView state=BookUi.text(this,"Đang mở dữ liệu đã lưu…",13,false);state.setPadding(dp(12),dp(4),dp(12),dp(4));state.setMinLines(1);listLoadStatus=state;root.addView(state);
    ListView list=eink?new PagedBookList(this):new ListView(this);currentList=list;list.setDivider(new android.graphics.drawable.ColorDrawable(eink?Color.BLACK:Color.rgb(225,230,228)));list.setDividerHeight(1);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));TextView empty=BookUi.text(this,"Đang mở dữ liệu đã lưu…",16,false);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(16),dp(16),dp(16),dp(16));root.addView(empty,new LinearLayout.LayoutParams(-1,0,1));list.setEmptyView(empty);
    int page=1;try{page=Integer.parseInt(android.net.Uri.parse(url).getQueryParameter("page"));}catch(Exception ignored){}final int sourcePage=page;LinearLayout paging=new LinearLayout(this);Button previous=button("‹ Trước",()->{if(eink&&hasPreviousScreen(list))((PagedBookList)list).turn(-1);else if(sourcePage>1)onlineList(title,sourcePageUrl(url,sourcePage-1));});Button next=button("Sau ›",()->{if(eink&&hasNextScreen(list))((PagedBookList)list).turn(1);else onlineList(title,sourcePageUrl(url,sourcePage+1));});paging.addView(previous,new LinearLayout.LayoutParams(0,-2,1));TextView range=BookUi.text(this,"Kết quả "+sourcePage,13,false);range.setGravity(Gravity.CENTER);paging.addView(range,new LinearLayout.LayoutParams(0,-1,1));paging.addView(next,new LinearLayout.LayoutParams(0,-2,1));if(eink){paging.removeView(range);range.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);range.setPadding(dp(8),0,dp(10),0);root.addView(range,new LinearLayout.LayoutParams(-1,dp(22)));range.setContentDescription("Trang kết quả; dùng phím âm lượng để chuyển trang");range.setOnClickListener(v->new ReaderDialogBuilder(this).setItems(new String[]{"Trang trước","Trang sau"},(d,n)->{if(n==0)previous.performClick();else next.performClick();}).show());((PagedBookList)list).atEdges(()->{if(sourcePage>1)onlineList(title,sourcePageUrl(url,sourcePage-1));},()->onlineList(title,sourcePageUrl(url,sourcePage+1)));}else list.addFooterView(paging,null,false);
    list.setOnScrollListener(new AbsListView.OnScrollListener(){public void onScrollStateChanged(AbsListView v,int state){}public void onScroll(AbsListView v,int first,int visible,int total){int count=eink?((PagedBookList)list).contentCount():Math.max(0,total-1),last=first;for(int child=0;child<list.getChildCount();child++)if(list.getChildAt(child).getBottom()<=list.getHeight()-list.getPaddingBottom())last=first+child+1;String label=count==0?"Chưa có dữ liệu":(eink?"Trang "+sourcePage+" · ":"")+(first+1)+"–"+Math.min(count,Math.max(first+1,last));if(!label.contentEquals(range.getText()))range.setText(label);previous.setEnabled(hasPreviousScreen(list)||sourcePage>1);}});
    reload[0]=()->loadDiscoveryList(list,empty,state,title,url,true);
    loadDiscoveryList(list,empty,state,title,url,false);
  }

  private int discoveryOpeningGeneration=-1,discoveryLoadSequence;
  private void loadDiscoveryList(ListView list,TextView empty,TextView state,String title,String url,boolean force){
    final int token=generation,request=++discoveryLoadSequence;
    state.setText(force?"Đang cập nhật danh sách…":"Đang mở bản đã lưu…");
    viewCacheIo.execute(()->{
      JSONObject cached=PreparedViews.load(this,url);
      if(cached!=null)runOnUiThread(()->{if(token==generation&&request==discoveryLoadSequence&&discoveryOpeningGeneration!=token){showPreparedStories(list,cached,title,url);state.setText(force?"Đang cập nhật danh sách…":"Bản đã lưu");}});
      if(!force&&cached!=null&&DeviceProfile.eink(this))return;
      if(!ReadSync.connected(this)){runOnUiThread(()->{if(token!=generation||request!=discoveryLoadSequence)return;state.setText(cached==null?"Offline · Chưa có bản lưu":"Bản đã lưu · Offline");if(cached==null)empty.setText("Chưa có nội dung trên máy. Kết nối mạng rồi bấm nút làm mới ở góc phải.");});return;}
      preparedIo.execute(()->{try{
        JSONObject fresh;
        if(force&&ServerSource.available(this)){try{fresh=preparedView(url,true);}catch(Exception error){ServerSource.failed(this,error);fresh=directView(url);}}
        else fresh=refreshView(url);
        final JSONObject ready=fresh;
        runOnUiThread(()->{if(token!=generation||request!=discoveryLoadSequence||discoveryOpeningGeneration==token)return;showPreparedStories(list,ready,title,url);state.setText("Đã cập nhật");});
      }catch(Exception error){runOnUiThread(()->{if(token!=generation||request!=discoveryLoadSequence)return;state.setText(cached!=null?"Bản đã lưu · Chưa cập nhật được":"Chưa lấy được danh sách · Bấm làm mới để thử lại");if(cached==null)empty.setText("Chưa có danh sách. Kiểm tra kết nối hoặc đăng nhập Hako trên server.");});}});
    });
  }

  private String discoveryCategory(String url){android.net.Uri u=android.net.Uri.parse(url);return "1".equals(u.getQueryParameter("convert"))?"AI dịch":"1".equals(u.getQueryParameter("sangtac"))?"Sáng tác":"Truyện dịch";}
  private void discoveryFilters(String title,String url){new ReaderDialogBuilder(this).setItems(new String[]{"Truyện dịch","AI dịch","Sáng tác","Chỉ truyện hoàn thành","Mọi trạng thái"},(d,n)->{String target=url;if(n<3){for(String key:new String[]{"truyendich","convert","sangtac"})target=onlineParam(target,key,"");target=onlineParam(target,new String[]{"truyendich","convert","sangtac"}[n],"1");}else target=onlineParam(target,"hoanthanh",n==3?"1":"");onlineList(title,target);}).show();}
  private boolean hasPreviousScreen(ListView list){if(list instanceof PagedBookList)return ((PagedBookList)list).hasPreviousPage();return list.getFirstVisiblePosition()>0||(list.getChildCount()>0&&list.getChildAt(0).getTop()<list.getPaddingTop());}
  private boolean hasNextScreen(ListView list){if(list instanceof PagedBookList)return ((PagedBookList)list).hasNextPage();return list.getLastVisiblePosition()<list.getCount()-1||(list.getChildCount()>0&&list.getChildAt(list.getChildCount()-1).getBottom()>list.getHeight()-list.getPaddingBottom());}
  private void discoveryAction(JSONObject row,boolean download){
    final String bid=row.optString("id"),url=HakoParser.sharedUrl(row.optString("url"));final Store.Book[] book={null};final boolean[] favorite={false};
    taskOp("book.info",download?"Đang mở lựa chọn tải…":"Đang lưu yêu thích…",()->{store.putBook(new HakoParser.Link(bid,row.optString("title"),url));if(download){if(ServerSource.available(this))applyPreparedBook(preparedView(url,false));else Repository.catalog(this,store.book(bid));book[0]=store.book(bid);}else{Store.Book saved=store.book(bid);favorite[0]=saved!=null&&!saved.pinned;store.pin(bid,favorite[0]);}return null;},()->{
      if(download&&book[0]!=null)bookMenu(book[0]);else{try{row.put("favorite",favorite[0]);}catch(Exception ignored){}if(currentList!=null){android.widget.ListAdapter adapter=currentList.getAdapter();if(adapter instanceof android.widget.HeaderViewListAdapter)adapter=((android.widget.HeaderViewListAdapter)adapter).getWrappedAdapter();if(adapter instanceof BaseAdapter)((BaseAdapter)adapter).notifyDataSetChanged();}showActionFeedback(favorite[0]?"Đã thêm vào Yêu thích":"Đã bỏ Yêu thích");}
    });
  }
  private void showPreparedStories(ListView list,JSONObject data,String title,String url){
    List<JSONObject> rows=new ArrayList<>();JSONArray items=data.optJSONArray("books");Map<String,Boolean> favorites=new HashMap<>();if(readyLibrary!=null)for(Store.Book b:readyLibrary.books)favorites.put(b.id,b.pinned);
    if(items!=null)for(int n=0;n<items.length();n++){JSONObject row=items.optJSONObject(n);if(row!=null){if(favorites.containsKey(row.optString("id")))try{row.put("favorite",favorites.get(row.optString("id")));}catch(Exception ignored){}rows.add(row);}}
    list.setAdapter(new ArrayAdapter<JSONObject>(this,0,rows){public View getView(int n,View recycled,ViewGroup parent){
      JSONObject row=getItem(n);boolean eink=DeviceProfile.eink(MainActivity.this);
      Button favorite=button(row.optBoolean("favorite")?"♥":"♡",()->discoveryAction(row,false));favorite.setContentDescription(row.optBoolean("favorite")?"Bỏ yêu thích":"Thêm yêu thích");favorite.setTextSize(20);
      Button download=button("↓",()->discoveryAction(row,true));download.setContentDescription(eink?"Tải chữ":"Tải truyện");download.setTextSize(20);
      String latest=row.optString("latest_chapter",row.optString("info")).replace(row.optString("title"),"").trim();
      LinearLayout card=new LinearLayout(MainActivity.this);
      if(eink){
        // Fixed frame: two title lines, two detail lines, both actions stacked at the right.
        card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(dp(12),dp(3),dp(4),dp(3));
        LinearLayout words=new LinearLayout(MainActivity.this);words.setOrientation(1);
        TextView name=BookUi.text(MainActivity.this,row.optString("title"),16,true);words.addView(name);
        LinearLayout detail=new LinearLayout(MainActivity.this);detail.setOrientation(1);
        String extra=joined(row.optString("status"),row.optString("updated_text"));
        TextView chapter=BookUi.text(MainActivity.this,latest,14,false),note=extra.isEmpty()?null:BookUi.text(MainActivity.this,extra,14,false);detail.addView(chapter);if(note!=null)detail.addView(note);words.addView(detail);
        card.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout column=new LinearLayout(MainActivity.this);column.setOrientation(1);column.addView(favorite,new LinearLayout.LayoutParams(dp(48),dp(48)));column.addView(download,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout.LayoutParams beside=new LinearLayout.LayoutParams(dp(48),-2);beside.setMargins(dp(6),0,0,0);card.addView(column,beside);
        EinkStyle.applyTree(card);BookUi.lines(name,2);BookUi.lines(chapter,note==null?2:1);if(note!=null)BookUi.lines(note,1);
      }else{
        card.setOrientation(1);card.setPadding(dp(16),dp(10),dp(16),dp(10));
        LinearLayout identity=new LinearLayout(MainActivity.this);
        ImageView cover=new ImageView(MainActivity.this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setContentDescription("Ảnh bìa "+row.optString("title"));identity.addView(cover,new LinearLayout.LayoutParams(dp(64),dp(96)));loadCover(cover,row.optString("cover_asset"),row.optString("cover_url"));
        LinearLayout labels=new LinearLayout(MainActivity.this);labels.setOrientation(1);labels.setPadding(dp(12),0,0,0);labels.addView(BookUi.text(MainActivity.this,row.optString("title"),18,true));
        labels.addView(BookUi.text(MainActivity.this,row.optString("category")+(row.optString("status").isEmpty()?"":" · "+row.optString("status")),14,false),new LinearLayout.LayoutParams(-1,-2));
        BookUi.Flow actions=BookUi.flow(MainActivity.this);actions.addView(favorite,new ViewGroup.LayoutParams(dp(48),dp(48)));actions.addView(download,new ViewGroup.LayoutParams(dp(48),dp(48)));labels.addView(actions,new LinearLayout.LayoutParams(-1,-2));
        JSONArray tags=row.optJSONArray("tags");if(tags!=null&&tags.length()>0)labels.addView(BookUi.text(MainActivity.this,android.text.TextUtils.join(" · ",jsonStrings(tags)),13,false));
        identity.addView(labels,new LinearLayout.LayoutParams(0,-2,1));card.addView(identity);
        if(!latest.isEmpty())card.addView(BookUi.text(MainActivity.this,latest,14,false));
        if(!row.optString("updated_text").isEmpty())card.addView(BookUi.text(MainActivity.this,row.optString("updated_text"),13,false));
      }
      card.setOnClickListener(v->openDiscovery(row,list,title,url));return card;
    }});
    if(rows.isEmpty()&&list.getEmptyView() instanceof TextView)((TextView)list.getEmptyView()).setText(android.net.Uri.parse(url).getPath().equals("/tim-kiem")?"Không tìm thấy truyện phù hợp. Hãy thử từ khóa khác.":"Danh sách hiện chưa có truyện phù hợp với bộ lọc.");
    list.setOnItemClickListener((a,v,n,id)->{if(n<rows.size())openDiscovery(rows.get(n),list,title,url);});
    if(url.equals(restoreOnlineUrl)){final int first=restoreOnlineFirst,offset=restoreOnlineOffset;restoreOnlineUrl="";list.post(()->list.setSelectionFromTop(first,offset));}
  }
  private void openDiscovery(JSONObject row,ListView list,String title,String url){
    final int token=generation;if(discoveryOpeningGeneration==token)return;discoveryOpeningGeneration=token;
    final int first=list.getFirstVisiblePosition(),offset=list.getChildAt(0)==null?0:list.getChildAt(0).getTop();
    final TextView indicator=listLoadStatus;if(indicator!=null)indicator.setText("Đang lấy thông tin…");
    HakoParser.Link link=new HakoParser.Link(row.optString("id"),row.optString("title"),HakoParser.sharedUrl(row.optString("url")));
    preparedIo.execute(()->{try{
      StoryInfo saved=null;try{saved=StoryInfo.load(this,link.id);}catch(Exception ignored){}
      Store.Book book=store.book(link.id);
      if(saved==null||saved.fetchedAt<=0||book==null||(!DeviceProfile.eink(this)&&System.currentTimeMillis()-saved.fetchedAt>300000)){
        Repository.init(this);Repository.allowed(this);
        boolean received=false;
        if(ServerSource.available(this))try{JSONObject data=preparedView(link.url,false);applyPreparedBook(data);saved=StoryInfo.prepared(data.getJSONObject("book"));received=true;}catch(Exception error){ServerSource.failed(this,error);}
        if(!received){ServerSource.directAllowed(this);String html=Repository.page(link.url,false);saved=StoryInfo.parse(html,link.url);if(saved.id.isEmpty())throw new IOException("Không nhận dạng được truyện");store.putBook(new HakoParser.Link(saved.id,saved.title,saved.url));List<HakoParser.Link> chapters=HakoParser.chapters(html,link.url);if(!chapters.isEmpty())store.catalog(saved.id,chapters);}
        saved.save(this);book=store.book(link.id);
      }
      TocState.Entry detail=TocState.load(this,link.id);if(detail==null)detail=TocState.refresh(this,link.id);
      final StoryInfo ready=saved;final Store.Book readyBook=book;final TocState.Entry readyToc=detail;final List<VolumeGroup> groups=detail==null?new ArrayList<>():preparedGroups(detail);
      runOnUiThread(()->{if(discoveryOpeningGeneration==token)discoveryOpeningGeneration=-1;if(token!=generation)return;navStack.push(()->{restoreOnlineUrl=url;restoreOnlineFirst=first;restoreOnlineOffset=offset;onlineList(title,url);});tocEntry=readyToc;tocGroups=groups;renderStoryInfo(ready,readyBook);});
    }catch(Exception error){runOnUiThread(()->{if(discoveryOpeningGeneration==token)discoveryOpeningGeneration=-1;if(token==generation&&indicator!=null)indicator.setText("Chưa lấy được thông tin · Bấm lại truyện để thử lại");});}});
  }

  private void settings(){LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(12),dp(8),dp(12),dp(8));final Dialog[] panel={null};box.addView(button("Hiển thị & thao tác đọc",()->{panel[0].dismiss();readingSettings();}));box.addView(button("Tải & lưu ngoại tuyến",()->{panel[0].dismiss();downloadSettings();}));box.addView(button("Kết nối & nguồn nội dung",()->{panel[0].dismiss();connectionSettings();}));box.addView(text("Đồng bộ vị trí tự động khi rời chương. Báo cáo và công tắc log nằm trên màn hình chính.",14));panel[0]=fullScreenPanel("Cài đặt",box,null);settingsDialog=panel[0];}
  private void downloadSettings(){LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(12),dp(8),dp(12),dp(8));CheckBox charging=check("Tự cập nhật khi sạc và có Wi-Fi",prefs.getBoolean("charging",true));box.addView(charging);charging.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("charging",on).apply();ChargeJob.schedule(this,on);});box.addView(text("Mỗi đợt 15 chương chữ, gồm chương đang đọc. Đến chương chữ thứ 14 chuẩn bị đợt tiếp. Minh họa không tính vào 15 chương. Dùng lại nội dung hợp lệ; giữ 3 chương phía trước. Tải toàn bộ là thao tác riêng trong menu truyện.",15));box.addView(text("Máy này và Nơi khác lưu là hai trạng thái riêng. Chỉ file đã tải trên máy này mới đọc được khi mất mạng.",14));
    final int[] ages={0,14,30,90},budgets={0,256,512,1024,2048};
    Button age=button("",()->{});Runnable ageLabel=()->age.setText("Giữ cache cũ: "+(prefs.getInt("cache_retention_days",0)==0?"Đến khi tự xóa":prefs.getInt("cache_retention_days",0)+" ngày"));ageLabel.run();
    age.setOnClickListener(v->{int at=0;for(int i=0;i<ages.length;i++)if(ages[i]==prefs.getInt("cache_retention_days",0))at=i;prefs.edit().putInt("cache_retention_days",ages[(at+1)%ages.length]).remove("cache_maintenance_at").apply();ageLabel.run();});box.addView(age);
    Button budget=button("",()->{});Runnable budgetLabel=()->budget.setText("Ngân sách cache: "+(prefs.getInt("cache_budget_mb",0)==0?"Không tự giới hạn":prefs.getInt("cache_budget_mb",0)+" MB"));budgetLabel.run();
    budget.setOnClickListener(v->{int at=0;for(int i=0;i<budgets.length;i++)if(budgets[i]==prefs.getInt("cache_budget_mb",0))at=i;prefs.edit().putInt("cache_budget_mb",budgets[(at+1)%budgets.length]).remove("cache_maintenance_at").apply();budgetLabel.run();});box.addView(budget);
    box.addView(text("Chỉ dọn cache cũ đã đọc, có bản trên server đã xác nhận, khi sạc và có Wi-Fi. Luôn giữ truyện đọc dở, yêu thích, tải toàn bộ, đánh dấu và dữ liệu chưa gửi. Dữ liệu được bảo vệ có thể vượt ngân sách.",14));settingsDialog=fullScreenPanel("Tải & lưu ngoại tuyến",box,null);}
 private JSONObject directView(String url)throws Exception{Repository.init(this);String html=Repository.page(url,false);JSONArray rows=new JSONArray();for(HakoParser.Link link:HakoParser.storyList(html,url))rows.put(new JSONObject().put("id",link.id).put("title",link.title).put("url",link.url).put("info",link.info).put("category",link.id.startsWith("ai-dich-")?"AI dịch":link.id.startsWith("sang-tac-")?"Sáng tác":"Truyện dịch"));JSONObject data=new JSONObject().put("books",rows).put("updated_at",System.currentTimeMillis()/1000);PreparedViews.save(this,url,data);return data;}
 private JSONObject refreshView(String url)throws Exception{if(ServerSource.available(this))try{return preparedView(url,false);}catch(Exception failure){ServerSource.failed(this,failure);}ServerSource.directAllowed(this);return directView(url);}
}
