package vn.nanase.hako;
import android.content.Context;
import android.view.Gravity;
import android.widget.*;
/** Whole controls and line-aligned continuation for oversized text. */
public final class SettingsPages extends LinearLayout {
 private final EinkScrollView viewport;
 private Button previousButton,nextButton;
 public SettingsPages(Context c,LinearLayout rows){this(c,rows,false);}
 public SettingsPages(Context c,LinearLayout rows,boolean compact){super(c);setOrientation(VERTICAL);viewport=new EinkScrollView(c);viewport.addView(rows);addView(viewport,new LinearLayout.LayoutParams(-1,0,1));LinearLayout controls=new LinearLayout(c);Button previous=new Button(c);previous.setText("← Trước");previous.setOnClickListener(v->turn(-1));controls.addView(previous,new LinearLayout.LayoutParams(0,-2,1));TextView count=new TextView(c);count.setGravity(Gravity.CENTER);controls.addView(count,new LinearLayout.LayoutParams(0,-1,1));Button next=new Button(c);next.setText("Sau →");next.setOnClickListener(v->turn(1));controls.addView(next,new LinearLayout.LayoutParams(0,-2,1));previousButton=previous;nextButton=next;if(compact){controls.removeView(count);count.setTextSize(12);count.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);count.setPadding(0,0,BookUi.dp(c,10),0);addView(count,new LinearLayout.LayoutParams(-1,BookUi.dp(c,22)));count.setOnClickListener(v->new ReaderDialogBuilder(c).setItems(new String[]{"Trang trước","Trang sau"},(d,n)->turn(n==0?-1:1)).show());}else addView(controls);viewport.onPageChanged(()->{int page=viewport.page(),total=viewport.pageCount();String label=(page+1)+" / "+total;if(!label.contentEquals(count.getText()))count.setText(label);previous.setEnabled(page>0);next.setEnabled(page+1<total);int shown=total>1?VISIBLE:GONE;if(controls.getVisibility()!=shown)controls.setVisibility(shown);if(compact&&count.getVisibility()!=shown)count.setVisibility(shown);});}
 public ScrollView viewport(){return viewport;}
 SettingsPages labels(String previous,String next){previousButton.setText(previous);nextButton.setText(next);for(Button key:new Button[]{previousButton,nextButton}){key.setAllCaps(false);key.setSingleLine(true);}((LinearLayout)previousButton.getParent()).setBaselineAligned(false);return this;}
 public void turn(int direction){viewport.turn(direction);}
}
