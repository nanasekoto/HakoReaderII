package vn.nanase.hako;

/** Registry of content sources, routed by SourceRoutes. */
final class Sources {
  private Sources() {}

  /**
   * Source that owns a book or chapter ID. Phase 1: every stored book is Hako, so an ID no source
   * claims (for example one the server introduced) still goes to Hako instead of failing.
   */
  static BookSource forBook(String bookId) {
    return HakoSource.INSTANCE;
  }

  /** Source that accepts a pasted URL, or null when none does. */
  static BookSource forUrl(String url) {
    return SourceRoutes.HAKO.equals(SourceRoutes.forUrl(url)) ? HakoSource.INSTANCE : null;
  }
}
