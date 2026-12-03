package vn.nanase.hako;
import java.util.List;
public final class SourceRoutesTest {
 static void eq(String got,String want,String msg){if(!want.equals(got))throw new AssertionError(msg+": got '"+got+"', want '"+want+"'");}
 public static void main(String[] args){
  // Book and chapter IDs that Hako owns today must keep routing to Hako (no data migration).
  for(String id:new String[]{"truyen-26739","ai-dich-5","sang-tac-6","truyen-26739-123"})eq(SourceRoutes.forBookId(id),SourceRoutes.HAKO,"Hako ID "+id);
  // IDs no source claims stay unclaimed; Sources decides the phase-1 fallback, not the table.
  for(String id:new String[]{"local-abc","truyenx-1",""})eq(SourceRoutes.forBookId(id),"","Unclaimed ID "+id);
  eq(SourceRoutes.forBookId(null),"","Null ID");
  eq(SourceRoutes.forUrl("https://docln.sbs/truyen/26739-test/c123-x"),SourceRoutes.HAKO,"Hako chapter URL");
  eq(SourceRoutes.forUrl("https://docln.sbs/truyen/26739-test"),SourceRoutes.HAKO,"Hako story URL");
  for(String url:new String[]{"https://evil.example/truyen/26739-test","javascript:alert(1)","",null})eq(SourceRoutes.forUrl(url),"","Foreign URL "+url);
  // Guard against prefix drift: every story type HakoParser accepts must be claimed by a Hako prefix.
  List<String> prefixes=SourceRoutes.bookPrefixes(SourceRoutes.HAKO);
  eq(String.valueOf(prefixes),"[truyen-, ai-dich-, sang-tac-]","Hako prefixes");
  for(String type:new String[]{"truyen","ai-dich","sang-tac"}){
   String id=HakoParser.storyId("https://docln.sbs/"+type+"/12-x");boolean claimed=false;
   for(String p:prefixes)if(id.startsWith(p))claimed=true;
   if(!claimed)throw new AssertionError("Story type "+type+" -> '"+id+"' not claimed by a Hako prefix");
  }
  for(String p:prefixes)if(!p.matches("[a-z0-9-]+")||!p.endsWith("-"))throw new AssertionError("Prefix must be [a-z0-9-]+ ending in '-': "+p);
  if(!SourceRoutes.bookPrefixes("other").isEmpty())throw new AssertionError("Unknown source has no prefixes");
  try{prefixes.add("x-");throw new AssertionError("Prefix list must be unmodifiable");}catch(UnsupportedOperationException expected){}
 }
}
