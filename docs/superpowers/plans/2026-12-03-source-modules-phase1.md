# Source modules — Phase 0–1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Put Hako behind one `BookSource` interface so later sources (own books via the Ubuntu server, other websites) plug in, with **no behaviour change** for Hako.

**Architecture:** A pure-Java `SourceRoutes` decides which source owns a book ID or URL (JVM-testable). An Android-side `BookSource` interface with one implementation, `HakoSource`, receives the Hako-specific *fetch* branches that today sit inside `Repository.add`, `Repository.catalog` and `Repository.downloadChapter`, plus the "mark read on the website" action from `ReadSync.web`. `Repository` keeps every public signature, all Store writes it does today, locks, queue, reports and validation; it only asks `Sources` which module to call. Code moves verbatim: same order of server-first → direct, same exceptions, same messages.

**Tech Stack:** Android Java (package `vn.nanase.hako`), jsoup. No JDK locally: verification is GitHub Actions `Build Hako Pocket` (`test.sh` JVM tests, then `tests/android` instrumentation on S4 API30 and phone API34 emulators, QA fixture journey, release build).

**Spec:** `docs/superpowers/specs/2026-12-03-source-modules-design.md`

## Global Constraints

- Keep `vn.nanase.hako`, signing key, SQLite schema v3, book/chapter IDs and cache path `files/chapters/<id>/content.html`. No migration.
- Hako IDs stay `truyen-<n>`, `ai-dich-<n>`, `sang-tac-<n>` (chapters `<type>-<n>-<n>`). All IDs must match `[a-z0-9-]+`.
- Offline reading must not start Gecko/WebView. Do not change when the browser starts.
- Do not weaken, delete or loosen any existing test. `tests/android/ReadQueueWorkflowTest` replaces `ReadSync.web` — the `ReadSync.Web` interface and the `static volatile Web web` field must stay as they are.
- Do not touch `MainActivity.java` in phase 1.
- Do not change `version.properties` (no release in this plan).
- Branch `feature/source-modules` (from `main` at `a37dbfa`). Commits are local; pushing / opening the PR needs the owner's OK (ask once before the first push).
- Phase-1 fallback: a book ID no source claims is routed to Hako (today every book is Hako; server-provided IDs must never start failing).

## Decisions taken while planning (spec deviations, recorded in the spec §10)

- Classes stay in package `vn.nanase.hako` (not `.source`): `ServerSource.catalog/download/available/failed` are package-private and must not be widened.
- Phase-1 `BookSource` writes to `Store` itself where Hako already does (the server path `ServerSource.catalog` writes the Store in one go). "Module only returns data" is the target for new sources, not a phase-1 refactor.
- Shelf import (`Repository.importShelf`), search and `Repository.fetch/page/pageAt` stay where they are in phase 1: they are Hako-only, use `Repository` private state or are called from `MainActivity`. They move when a second source needs them (phase 3).
- No `Capability` enum yet: nothing reads it until phase 2 UI.

## Review Focus

1. **Server fallback order** — server path tried first, on failure `ServerSource.failed(c,e)` (15 s back-off) then direct; a reviewer must see identical order in `add`, `refreshCatalog`, `deliverChapter`.
2. **Stop / pending images must still propagate** — `ServerSource.PendingImages` and `InterruptedIOException` thrown from the server download must not be swallowed by `deliverChapter` (Stop button and image wait rely on them).
3. **Unknown or odd book IDs** — an ID that `SourceRoutes` does not claim must still go to Hako (test in Task 1: `Sources` fallback documented; `SourceRoutes.forBookId("x")` returns `""`).
4. **Bad URL text in "add book"** — message stays exactly `Dán URL truyện hoặc chương từ docln.sbs`, raised before `allowed(c)` as today.
5. **Server catalog path skips `establishReadBaseline`** — today only the direct path calls it; moving the code must keep that asymmetry.

---

### Task 1: Pure routing table `SourceRoutes` + JVM test

**Files:**
- Create: `app/src/main/java/vn/nanase/hako/SourceRoutes.java`
- Create: `tests/SourceRoutesTest.java` (package `vn.nanase.hako`, same style as `tests/CachePolicyTest.java`)
- Modify: `test.sh` (add `SourceRoutes` to the `javac` source list and `SourceRoutesTest` to the second `for test in …` loop)

**Interfaces:**
- Produces:
  - `final class SourceRoutes` with `static final String HAKO = "hako";`
  - `static String forBookId(String bookOrChapterId)` → `"hako"` when the ID starts with `truyen-`, `ai-dich-` or `sang-tac-`; `""` otherwise (also for `null`/empty).
  - `static String forUrl(String url)` → `"hako"` when `!HakoParser.storyId(HakoParser.storyUrl(url)).isEmpty()`; `""` otherwise; never throws.
  - `static List<String> bookPrefixes(String source)` → unmodifiable list; for `"hako"` exactly `["truyen-","ai-dich-","sang-tac-"]`, else empty.

- [ ] **Step 1: Write the failing test** `SourceRoutesTest.main` with assertions:
  - `forBookId("truyen-26739")`, `forBookId("ai-dich-5")`, `forBookId("sang-tac-6")`, `forBookId("truyen-26739-123")` all equal `"hako"`.
  - `forBookId("local-abc")`, `forBookId("truyenx-1")`, `forBookId("")`, `forBookId(null)` all equal `""`.
  - `forUrl("https://docln.sbs/truyen/26739-test/c123-x")` and `forUrl("https://docln.sbs/truyen/26739-test")` equal `"hako"`.
  - `forUrl("https://evil.example/truyen/26739-test")`, `forUrl("javascript:alert(1)")`, `forUrl("")` equal `""`.
  - For each of the three Hako path types (`truyen`, `ai-dich`, `sang-tac`): `HakoParser.storyId("https://docln.sbs/<type>/12-x")` starts with one of `bookPrefixes("hako")` (guards prefix drift against `HakoParser.STORY`).
  - Every prefix in `bookPrefixes("hako")` matches `[a-z0-9-]+` and ends with `-`.
- [ ] **Step 2: Add the file to `test.sh` and confirm the test fails** — no local JDK: confirm by reading that `SourceRoutes` does not exist yet; the real red→green run is CI in Task 5.
- [ ] **Step 3: Implement `SourceRoutes`** in `app/src/main/java/vn/nanase/hako/SourceRoutes.java` (pure Java, no Android imports; only `HakoParser`, `java.util`).
- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/vn/nanase/hako/SourceRoutes.java tests/SourceRoutesTest.java test.sh
git commit -m "feat(source): pure routing table for book sources (phase 0)"
```

### Task 2: `BookSource`, `Sources`, `HakoSource` — add book and catalog

**Files:**
- Create: `app/src/main/java/vn/nanase/hako/BookSource.java`
- Create: `app/src/main/java/vn/nanase/hako/Sources.java`
- Create: `app/src/main/java/vn/nanase/hako/HakoSource.java`
- Modify: `app/src/main/java/vn/nanase/hako/Repository.java:212-229` (`add`) and `:252-268` (`catalog(Context,Store.Book,boolean)`)

**Interfaces:**
- Consumes: `SourceRoutes.forBookId/forUrl/HAKO` (Task 1).
- Produces:
  ```java
  interface BookSource {
    String id();
    Store.Book add(Context c, String url) throws Exception;
    void refreshCatalog(Context c, Store.Book b, boolean force) throws Exception;
    boolean deliverChapter(Context c, Store.Chapter ch, boolean force, boolean imagesOnly) throws Exception; // Task 3
    String chapterHtml(Context c, Store.Chapter ch) throws Exception;                                      // Task 3
    void repairImages(Context c, Store.Chapter ch);                                                         // Task 3
    String markRead(Context c, String bookId) throws Exception;                                             // Task 4
  }
  final class Sources {
    static BookSource forBook(String bookId); // SourceRoutes.forBookId; "" → HAKO (phase-1 fallback, comment says so)
    static BookSource forUrl(String url);     // null when SourceRoutes.forUrl(url) is ""
  }
  final class HakoSource implements BookSource { static final HakoSource INSTANCE; id() == "hako" }
  ```
  Declare all seven methods now; Task 3/4 methods may `throw new UnsupportedOperationException()` until their task replaces them (none is called before then).

- [ ] **Step 1: Implement `BookSource`, `Sources`, `HakoSource.id/add/refreshCatalog`.**
  - `HakoSource.add(c,url)` = today's `Repository.add` body from `allowed(c);` to `return s.book(id);` **verbatim** (it computes `u`/`id` itself; calls `Repository.allowed(c)` and `Repository.page(u,true)`).
  - `HakoSource.refreshCatalog(c,b,force)` = today's lines from `if(ServerSource.available(c))…` to `Store.get(c).establishReadBaseline(b.id);` with the server branch ending in `return;` **without** calling `catalogVerified`/`LibraryState` (Repository does that after).
- [ ] **Step 2: Rewire `Repository`.**
  - `add`: keep the `storyUrl/storyId` check and the exact message `Dán URL truyện hoặc chương từ docln.sbs` first; then `BookSource s=Sources.forUrl(url); if(s==null) throw new IOException("Dán URL truyện hoặc chương từ docln.sbs"); return s.add(c,url);`.
  - `catalog(c,b,force)`: keep prefs / `UpdateReport` / `catalog_failed_` / `allowed(c)` / `shelfKey`; replace the fetch block with `Sources.forBook(b.id).refreshCatalog(c,b,force);` followed by `catalogVerified(c,b.id,shelfKey); LibraryState.changed(c,b.id,true);` — once, for both paths (today both paths call exactly these two after success).
- [ ] **Step 3: Diff check by reading** — `git diff Repository.java` shows only moved lines and the new calls; no message text changed; Review Focus 1, 4, 5 hold.
- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/vn/nanase/hako/{BookSource,Sources,HakoSource,Repository}.java
git commit -m "refactor(source): add book and catalog go through HakoSource"
```

### Task 3: Chapter download through `HakoSource`

**Files:**
- Modify: `app/src/main/java/vn/nanase/hako/HakoSource.java`
- Modify: `app/src/main/java/vn/nanase/hako/Repository.java:287-365` (`downloadChapter`)

**Interfaces:**
- Consumes: `BookSource.deliverChapter/chapterHtml/repairImages`, `Sources.forBook` (Task 2).
- Produces: implemented `HakoSource.deliverChapter`, `chapterHtml`, `repairImages`.

- [ ] **Step 1: Implement in `HakoSource`.**
  - `deliverChapter`: `false` when `!ServerSource.available(c)`; else `ServerSource.download(c,ch,force,imagesOnly)` → `true`; rethrow `ServerSource.PendingImages` and `InterruptedIOException`; any other exception → `ServerSource.failed(c,e)` and return `false`.
  - `chapterHtml`: `HakoParser.content(RenderedPage.chapter(c,ch.url), ch.url)`.
  - `repairImages`: `ServerSource.repairCachedImages(c,ch)`.
- [ ] **Step 2: Rewire `downloadChapter`.** At the top `BookSource src=Sources.forBook(c.book);`. Replace `ServerSource.repairCachedImages(ctx,c)` → `src.repairImages(ctx,c)`; the server `if(...)` line → `if(src.deliverChapter(ctx,c,force,imagesOnly))return;` (same position, right after `allowed(ctx);`); `HakoParser.content(RenderedPage.chapter(ctx,c.url), c.url)` → `src.chapterHtml(ctx,c)`. Everything else (pause, 64 MB check, cached-markup reuse, image loop with `HakoParser.imageFetchUrl/offlineImageName/imageAllowed`, `validContent`, cache gate, `ContentUpload.enqueue`) stays unchanged in `Repository`.
- [ ] **Step 3: Diff check by reading** — Review Focus 1 and 2 hold; no other line in `downloadChapter` changed.
- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/vn/nanase/hako/{HakoSource,Repository}.java
git commit -m "refactor(source): chapter fetch goes through HakoSource"
```

### Task 4: "Mark read on the website" through the source

**Files:**
- Modify: `app/src/main/java/vn/nanase/hako/HakoSource.java`
- Modify: `app/src/main/java/vn/nanase/hako/ReadSync.java:19` (default `web` only)

**Interfaces:**
- Consumes: `Sources.forBook` (Task 2).
- Produces: `HakoSource.markRead(c,bookId)` = `RenderedPage.action(c,HakoParser.ORIGIN+"/ke-sach","read:"+bookId.substring(bookId.lastIndexOf('-')+1))`.

- [ ] **Step 1: Implement `HakoSource.markRead`** with exactly the expression above.
- [ ] **Step 2: Change only the default `ReadSync.web`'s `action`** to `return Sources.forBook(id).markRead(c,id);`. `connected` and `catalog` stay identical; interface `ReadSync.Web` and field declaration unchanged (ReadQueueWorkflowTest swaps it).
- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/vn/nanase/hako/{HakoSource,ReadSync}.java
git commit -m "refactor(source): read mark on the website goes through HakoSource"
```

### Task 5: Spec note, CI proof, hand-over

**Files:**
- Modify: `docs/superpowers/specs/2026-12-03-source-modules-design.md` (add §10 "Ghi chú khi lập kế hoạch" with the four planning decisions above)
- Add: this plan file and the spec (first commit of both)

- [ ] **Step 1: Write spec §10 and commit spec + plan.**

```bash
git add docs/superpowers/specs/2026-12-03-source-modules-design.md docs/superpowers/plans/2026-12-03-source-modules-phase1.md
git commit -m "docs: source modules design and phase 1 plan"
```

- [ ] **Step 2: Ask the owner once for permission to push and open a draft PR to `main`.** Then `git push -u origin feature/source-modules` and `gh pr create --draft --base main`.
- [ ] **Step 3: Read the CI run of the PR** (`Build Hako Pocket`). Pass = all steps green: `test.sh` prints no AssertionError and includes `SourceRoutesTest`; `test-android.sh` on main build; "Android workflow and diagnostics gate"; "Isolated fixture library on S4 and phone emulators"; release ARM32 build and APK verify. Compare with the `main` run for `a37dbfa` (baseline): no step that passed there may fail here. If anything fails: fix on this branch, never loosen a test.
- [ ] **Step 4: Static check by grep** (expected results):
  - `grep -n "ServerSource\." Repository.java` → no hits inside `add`, `catalog(…force)`, `downloadChapter` (remaining hits only in `importShelf`, `pageAt`, pack/queue code).
  - `grep -n "RenderedPage\." Repository.java` → none.
  - `git diff a37dbfa -- app/src/main/java/vn/nanase/hako/Store.java version.properties app/src/main/java/vn/nanase/hako/MainActivity.java` → empty.
- [ ] **Step 5: Report** to the owner in Vietnamese: what moved, CI result per step with run link, what was not checked (no physical S4 run unless the owner asks for an install; JVM/emulator ≠ S4 proof). Leave the PR as draft until the owner says merge.
