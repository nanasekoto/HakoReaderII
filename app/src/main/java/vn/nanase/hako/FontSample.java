package vn.nanase.hako;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

/** One paragraph drawn the way the reader would draw it, for the S4 font comparison screen. */
final class FontSample extends View{
 private final TextPaint paint=new TextPaint();private final String text;private final float spacing;private final int side;private StaticLayout layout;
 FontSample(Context c,String text,Typeface face,boolean smooth,float sizePx,float stroke,float spacing,int sidePx){
  super(c);this.text=text;this.spacing=spacing;side=sidePx;
  paint.setAntiAlias(smooth);paint.setSubpixelText(false);paint.setColor(Color.BLACK);paint.setTypeface(face);paint.setTextSize(sizePx);
  if(stroke>0){paint.setStyle(Paint.Style.FILL_AND_STROKE);paint.setStrokeWidth(stroke);}
 }
 private StaticLayout layout(int w){w=Math.max(1,w);if(layout==null||layout.getWidth()!=w)layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,w).setLineSpacing(0,spacing).setIncludePad(false).build();return layout;}
 @Override protected void onMeasure(int ws,int hs){int w=MeasureSpec.getSize(ws);setMeasuredDimension(w,layout(w-2*side).getHeight()+side);}
 @Override protected void onDraw(Canvas c){c.save();c.translate(side,side/2f);layout(getWidth()-2*side).draw(c);c.restore();}
}
