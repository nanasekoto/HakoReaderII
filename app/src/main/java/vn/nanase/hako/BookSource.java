package vn.nanase.hako;

import android.content.Context;

/**
 * One content source (Hako today; own books via the server and other sites later).
 * Repository keeps locks, queues, validation, reports and shared Store bookkeeping; a source only
 * fetches. Phase 1: HakoSource still writes Store where Hako already did (server catalog).
 */
interface BookSource {
  String id();

  /** Adds the book for a pasted story/chapter URL, loads its catalog and selects the chapter. */
  Store.Book add(Context c, String url) throws Exception;

  /** Refreshes title/chapter list into Store. Caller marks the catalog verified afterwards. */
  void refreshCatalog(Context c, Store.Book b, boolean force) throws Exception;

  /** True when the source stored the chapter itself; false lets Repository fetch it directly. */
  boolean deliverChapter(Context c, Store.Chapter ch, boolean force, boolean imagesOnly) throws Exception;

  /** Cleaned chapter HTML for the shared image/validation/cache pipeline in Repository. */
  String chapterHtml(Context c, Store.Chapter ch) throws Exception;

  /** Called when readable text is cached; may schedule missing-image repair. */
  void repairImages(Context c, Store.Chapter ch);

  /** Marks the book read on the source website; returns the site's reply. */
  String markRead(Context c, String bookId) throws Exception;
}
