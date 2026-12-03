package vn.nanase.hako;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Which content source owns a book/chapter ID or URL. Pure Java so the JVM tests can pin it. */
final class SourceRoutes {
  static final String HAKO = "hako";
  private static final List<String> HAKO_PREFIXES =
      Collections.unmodifiableList(Arrays.asList("truyen-", "ai-dich-", "sang-tac-"));

  private SourceRoutes() {}

  /** Source key for a book or chapter ID, or "" when no source claims it. */
  static String forBookId(String id) {
    if (id == null) return "";
    for (String prefix : HAKO_PREFIXES) if (id.startsWith(prefix)) return HAKO;
    return "";
  }

  /** Source key for a pasted story/chapter URL, or "" when no source accepts it. Never throws. */
  static String forUrl(String url) {
    if (url == null) return "";
    try {
      return HakoParser.storyId(HakoParser.storyUrl(url)).isEmpty() ? "" : HAKO;
    } catch (RuntimeException ignored) {
      return "";
    }
  }

  static List<String> bookPrefixes(String source) {
    return HAKO.equals(source) ? HAKO_PREFIXES : Collections.<String>emptyList();
  }
}
