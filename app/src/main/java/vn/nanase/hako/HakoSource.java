package vn.nanase.hako;

import android.content.Context;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.List;

/** Hako (docln/hako): Ubuntu server first, then the direct Gecko/WebView path. */
final class HakoSource implements BookSource {
  static final HakoSource INSTANCE = new HakoSource();

  private HakoSource() {}

  @Override public String id() {return SourceRoutes.HAKO;}

  @Override public Store.Book add(Context c, String url) throws Exception {
    String u = HakoParser.storyUrl(url);
    String id = HakoParser.storyId(u);
    Repository.allowed(c);
    if(ServerSource.available(c)){try{Store.Book book=ServerSource.catalog(c,u,false);String cid=HakoParser.chapterId(url);if(!cid.isEmpty()&&Store.get(c).chapter(book.id,cid)!=null)Store.get(c).selectChapter(book.id,cid);return Store.get(c).book(book.id);}catch(Exception e){ServerSource.failed(c,e);}}
    String html = Repository.page(u, true);
    Store s = Store.get(c);
    s.putBook(new HakoParser.Link(id, HakoParser.title(html, u), u));
    List<HakoParser.Link> list = HakoParser.chapters(html, u);
    if (list.isEmpty())
      throw new IOException("Chưa lấy được mục lục. HAKO có thể đã đổi cấu trúc.");
    s.catalog(id, list);
    String cid = HakoParser.chapterId(url);
    if (!cid.isEmpty() && s.chapter(id, cid) != null) s.selectChapter(id, cid);
    return s.book(id);
  }

  /** The server path stores the catalog itself and, as before, skips establishReadBaseline. */
  @Override public void refreshCatalog(Context c, Store.Book b, boolean force) throws Exception {
    if(ServerSource.available(c)){try{ServerSource.catalog(c,b.url,force);return;}catch(Exception e){ServerSource.failed(c,e);}}
    String html = Repository.page(b.url, true);
    List<HakoParser.Link> ls = HakoParser.chapters(html, b.url);
    if (ls.isEmpty()) throw new IOException("Mục lục trống: " + b.title);
    Store.get(c).catalog(b.id, ls);
    Store.get(c).establishReadBaseline(b.id);
  }

  /** Stop (InterruptedIOException) and "images still preparing" must reach the caller unchanged. */
  @Override public boolean deliverChapter(Context c, Store.Chapter ch, boolean force, boolean imagesOnly) throws Exception {
    if(!ServerSource.available(c))return false;
    try{ServerSource.download(c,ch,force,imagesOnly);return true;}catch(ServerSource.PendingImages e){throw e;}catch(InterruptedIOException e){throw e;}catch(Exception e){ServerSource.failed(c,e);return false;}
  }

  @Override public String chapterHtml(Context c, Store.Chapter ch) throws Exception {
    return HakoParser.content(RenderedPage.chapter(c,ch.url), ch.url);
  }

  @Override public void repairImages(Context c, Store.Chapter ch) {
    ServerSource.repairCachedImages(c,ch);
  }

  /** Presses the shelf "read" action for this title on the selected Hako origin. */
  @Override public String markRead(Context c, String bookId) throws Exception {
    return RenderedPage.action(c,HakoParser.ORIGIN+"/ke-sach","read:"+bookId.substring(bookId.lastIndexOf('-')+1));
  }
}
