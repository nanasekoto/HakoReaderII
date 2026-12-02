package vn.nanase.hako;
import android.content.Context;import android.graphics.*;import android.view.View;
/** Small monochrome vectors, large touch targets. */
public final class IconButton extends View {
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final int kind;
 private final boolean squircle;
 /** S4: the frame is a square drawn inside the view, so wide cells do not stretch it and neighbours keep a gap. */
 private boolean framed,ready;private final Paint edge=new Paint();
 @Override public void setBackground(android.graphics.drawable.Drawable d){if(ready&&DeviceProfile.eink(getContext())){framed=d instanceof android.graphics.drawable.GradientDrawable;super.setBackground(null);invalidate();return;}super.setBackground(d);}
 boolean framed(){return framed;}
 /**
  * S4 uses gesture navigation with a 30px back-swipe strip on each side (measured). A tap on a header or bar button
  * that drifts a little there was taken as the start of a swipe and lost ("nút quay về đôi khi không nhận").
  * The system honours at most 200dp per edge, so only controls in the top or bottom 100dp opt out of the gesture.
  */
 @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
  super.onLayout(changed,l,t,r,b);
  if(android.os.Build.VERSION.SDK_INT<29||!DeviceProfile.eink(getContext()))return;
  int[] at=new int[2];getLocationInWindow(at);float d=getResources().getDisplayMetrics().density;int band=Math.round(100*d),screen=getRootView().getHeight();
  boolean edgeBand=at[1]<band||(screen>0&&at[1]+getHeight()>screen-band);
  java.util.List<Rect> want=edgeBand?java.util.Collections.singletonList(new Rect(0,0,getWidth(),getHeight())):java.util.Collections.emptyList();
  if(!want.equals(getSystemGestureExclusionRects()))setSystemGestureExclusionRects(want);
 }
 public IconButton(Context c,int k,String label,Runnable action){this(c,k,label,false,action);}
 protected void onMeasure(int widthSpec,int heightSpec){int target=Math.round(48*getResources().getDisplayMetrics().density);setMeasuredDimension(resolveSize(Math.max(target,getSuggestedMinimumWidth()),widthSpec),resolveSize(Math.max(target,getSuggestedMinimumHeight()),heightSpec));}
 public IconButton(Context c,int k,String label,boolean sq,Runnable action){super(c);kind=k;squircle=sq;setContentDescription(label);setTooltipText(label);setFocusable(true);setClickable(true);android.graphics.drawable.GradientDrawable frame=new android.graphics.drawable.GradientDrawable();frame.setColor(Color.WHITE);frame.setStroke(Math.max(1,(int)getResources().getDisplayMetrics().density),DeviceProfile.eink(c)?Color.BLACK:Color.rgb(220,225,228));frame.setCornerRadius(6*getResources().getDisplayMetrics().density);setBackground(frame);setStateListAnimator(null);if(DeviceProfile.eink(c)){framed=true;super.setBackground(null);}ready=true;setOnClickListener(v->action.run());}
 protected void onDraw(Canvas c){
  super.onDraw(c);
  if(framed){float d=getResources().getDisplayMetrics().density,gap=EinkStyle.frameGap(getContext()),side=Math.min(getWidth(),getHeight())-2*gap,l=(getWidth()-side)/2f,t=(getHeight()-side)/2f;edge.setAntiAlias(false);edge.setColor(Color.BLACK);edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(Math.max(1,Math.round(d)));c.drawRoundRect(l,t,l+side,t+side,6*d,6*d,edge);}
  float size=Math.min(Math.min(getWidth(),getHeight())*.64f,24*getResources().getDisplayMetrics().density);
  c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24,size/24);boolean eink=DeviceProfile.eink(getContext());p.setAntiAlias(!eink);p.setColor(Color.BLACK);p.setStrokeWidth(eink?EinkStyle.iconStroke(getContext(),kind,size/24):1.35f);p.setStyle(Paint.Style.STROKE);
  if(kind==0){Path q=new Path();q.moveTo(2,11);q.lineTo(12,2);q.lineTo(22,11);q.moveTo(5,9);q.lineTo(5,22);q.lineTo(19,22);q.lineTo(19,9);c.drawPath(q,p);}
  else if(kind==1){for(int y=5;y<=19;y+=7){c.drawLine(3,y,5,y,p);c.drawLine(9,y,22,y,p);}}
  else if(kind==2){Path q=new Path();q.moveTo(12,21);q.cubicTo(4,14,2,8.5f,6.5f,5);q.cubicTo(9.5f,2.5f,12,5.5f,12,6.5f);q.cubicTo(12,5.5f,14.5f,2.5f,17.5f,5);q.cubicTo(22,8.5f,20,14,12,21);q.close();c.drawPath(q,p);}
  else if(kind==3){p.setStyle(Paint.Style.FILL);p.setTextSize(18);p.setTypeface(Typeface.SERIF);c.drawText("Aa",0,19,p);}
  else if(kind==4){Path q=new Path();q.moveTo(17,2);q.lineTo(5,12);q.lineTo(17,22);q.close();c.drawPath(q,p);}
  else if(kind==5){Path q=new Path();q.moveTo(7,2);q.lineTo(19,12);q.lineTo(7,22);q.close();c.drawPath(q,p);}
  else if(kind==6){c.drawLine(12,1,12,12,p);c.drawArc(3,4,21,23,-55,290,false,p);}
  else if(kind==7){c.drawCircle(12,12,9,p);c.drawLine(12,5,12,12,p);c.drawLine(12,12,17,15,p);}
  else if(kind==8){c.drawArc(3,3,21,21,40,280,false,p);c.drawLine(19,2,21,8,p);c.drawLine(21,8,15,7,p);}
  else if(kind==9||kind==19){if(kind==19)p.setStyle(Paint.Style.FILL);Path q=new Path();for(int i=0;i<10;i++){double a=-Math.PI/2+i*Math.PI/5;float r=i%2==0?10:4.5f;float x=12+r*(float)Math.cos(a),y=12+r*(float)Math.sin(a);if(i==0)q.moveTo(x,y);else q.lineTo(x,y);}q.close();c.drawPath(q,p);}
  else if(kind==10){c.drawCircle(10,10,7,p);c.drawLine(15,15,22,22,p);}
  else if(kind==11){c.drawCircle(12,7,4,p);c.drawArc(3,12,21,28,180,180,false,p);}
  else if(kind==12){Path q=new Path();q.moveTo(7,3);q.lineTo(21,12);q.lineTo(7,21);q.close();c.drawPath(q,p);}
  else if(kind==13){for(int y=5;y<=19;y+=7)c.drawLine(2,y,22,y,p);c.drawCircle(7,5,2,p);c.drawCircle(17,12,2,p);c.drawCircle(10,19,2,p);}
  else if(kind==14){c.drawCircle(12,12,9,p);c.drawOval(6,3,18,21,p);c.drawLine(3,12,21,12,p);}
  else if(kind==16){Path q=new Path();q.moveTo(8,22);q.lineTo(16,22);q.lineTo(17,16);q.lineTo(18.5f,11);q.quadTo(18.5f,9,17,9);q.quadTo(15.5f,9,15.5f,11);q.lineTo(15.5f,7);q.quadTo(15.5f,5,14,5);q.quadTo(12.5f,5,12.5f,7);q.lineTo(12.5f,4);q.quadTo(12.5f,2,11,2);q.quadTo(9.5f,2,9.5f,4);q.lineTo(9.5f,7);q.quadTo(9.5f,5,8,5);q.quadTo(6.5f,5,6.5f,7);q.lineTo(6.5f,12);q.lineTo(5,12);q.quadTo(3.5f,12,4,14);q.lineTo(5.5f,17);q.close();c.drawPath(q,p);}
  else if(kind==17){c.drawLine(4,12,10,18,p);c.drawLine(10,18,20,6,p);}
  else if(kind==18){c.drawLine(12,2,12,16,p);c.drawLine(6,10,12,16,p);c.drawLine(12,16,18,10,p);c.drawLine(3,19,3,22,p);c.drawLine(3,22,21,22,p);c.drawLine(21,22,21,19,p);}
  else if(kind==22){c.drawRect(3,3,21,21,p);c.drawLine(6,12,10,16,p);c.drawLine(10,16,18,7,p);}
  else if(kind==23){c.drawLine(4,6,20,6,p);c.drawRect(6,6,18,21,p);c.drawLine(9,3,15,3,p);c.drawLine(10,10,10,18,p);c.drawLine(14,10,14,18,p);}
  else if(kind==20){c.drawRect(5,4,9,20,p);c.drawRect(15,4,19,20,p);}
  else if(kind==21){c.drawLine(6,3,6,21,p);c.drawLine(2,7,6,3,p);c.drawLine(6,3,10,7,p);c.drawLine(18,3,18,21,p);c.drawLine(14,17,18,21,p);c.drawLine(18,21,22,17,p);}
  else if(kind==25){c.drawRect(4,3,20,21,p);p.setStyle(Paint.Style.FILL);c.drawRect(4,3,12,21,p);}
  else if(kind==24){c.drawLine(3,7,14,7,p);c.drawLine(3,13,21,13,p);c.drawLine(3,19,21,19,p);p.setStyle(Paint.Style.FILL);c.drawCircle(19,6,3,p);}
  else {for(int x=4;x<=20;x+=8)c.drawCircle(x,12,1.5f,p);}c.restore();
 }
}

