package vn.nanase.hako;
import java.util.*;
/** Line geometry only. The saved line is a page boundary, preventing resume drift. */
public final class PageBreaks {
 public static List<Integer> split(int[] top,int[] bottom,int height,int anchor){return split(top,bottom,height,height,anchor);}
 /** The page that starts at line 0 may be shorter (S4 draws the chapter title above it). */
 public static List<Integer> split(int[] top,int[] bottom,int height,int firstHeight,int anchor){
  if(top.length!=bottom.length+1||height<=0)throw new IllegalArgumentException();
  ArrayList<Integer> result=new ArrayList<>();int first=0;
  while(first<bottom.length){result.add(first);int next=first;int limit=first==0&&firstHeight>0?Math.min(firstHeight,height):height;
   while(next<bottom.length&&bottom[next]-top[first]<=limit){if(next==anchor&&next>first)break;next++;}
   first=Math.max(first+1,next);
  }return result;
 }
}
