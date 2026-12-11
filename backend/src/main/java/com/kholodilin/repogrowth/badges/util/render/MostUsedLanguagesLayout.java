package com.kholodilin.repogrowth.badges.util.render;

import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.LanguagesBadgeStatus;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesModel;
import java.util.ArrayList;
import java.util.List;

/**
 * Geometry for the Most used languages card (width 360). Two legend columns when every name is
 * short; otherwise one column with wrapped names so long language names are never cut off.
 */
public final class MostUsedLanguagesLayout {
  public static final int WIDTH = 360;
  public static final int PAD = 16;
  public static final int RX = 10;
  public static final int BAR_HEIGHT = 10;
  public static final int ROW_HEIGHT = 22;
  public static final int LINE_HEIGHT = 14;
  public static final int COLUMN_GAP = 16;
  public static final int CONTENT_WIDTH = WIDTH - 2 * PAD;
  public static final int COLUMN_WIDTH = (CONTENT_WIDTH - COLUMN_GAP) / 2;

  private static final int TWO_COLUMN_NAME_CHARS = 13;
  private static final int SINGLE_COLUMN_NAME_CHARS = 36;
  private static final int MAX_NAME_LINES = 3;

  private MostUsedLanguagesLayout() {}

  /** One legend row positioned for rendering; {@code y} is the first text baseline. */
  public record Entry(LanguageShareItem item, int x, int width, int y, List<String> nameLines) {}

  public record Layout(
      int height,
      int titleY,
      int ownerY,
      int barY,
      boolean twoColumn,
      List<Entry> entries,
      int messageY,
      String message,
      int statusY,
      String status,
      int footerDividerY,
      int footerY) {}

  public static Layout measure(MostUsedLanguagesModel model) {
    int titleY = PAD + 16;
    boolean owner = model.showOwner() && !model.ownerLogin().isBlank();
    int ownerY = owner ? titleY + 20 : 0;
    int y = (owner ? ownerY : titleY) + 14;
    boolean hasData = model.hasData();
    int barY = hasData ? y : 0;
    List<Entry> entries = List.of();
    int messageY = 0;
    String message = hasData ? "" : message(model);
    boolean twoColumn = true;
    if (hasData) {
      List<LanguageShareItem> items = items(model);
      twoColumn =
          items.stream()
              .noneMatch(
                  i -> i.name().codePointCount(0, i.name().length()) > TWO_COLUMN_NAME_CHARS);
      y += BAR_HEIGHT + 8;
      entries = entries(items, twoColumn, y);
      y = bottom(entries, y);
    } else {
      messageY = y + 12;
      y = messageY + 6;
    }
    String status = status(model);
    int statusY = 0;
    if (!status.isEmpty()) {
      statusY = y + 14;
      y = statusY + 2;
    }
    int footerDividerY = y + 8;
    int footerY = footerDividerY + 18;
    return new Layout(
        footerY + PAD,
        titleY,
        ownerY,
        barY,
        twoColumn,
        entries,
        messageY,
        message,
        statusY,
        status,
        footerDividerY,
        footerY);
  }

  public static List<LanguageShareItem> items(MostUsedLanguagesModel model) {
    List<LanguageShareItem> items = new ArrayList<>(model.languages());
    if (model.other() != null) {
      items.add(model.other());
    }
    return items;
  }

  private static List<Entry> entries(List<LanguageShareItem> items, boolean twoColumn, int top) {
    List<Entry> out = new ArrayList<>(items.size());
    int rowTop = top;
    int perRow = twoColumn ? 2 : 1;
    int width = twoColumn ? COLUMN_WIDTH : CONTENT_WIDTH;
    int chars = twoColumn ? TWO_COLUMN_NAME_CHARS : SINGLE_COLUMN_NAME_CHARS;
    for (int start = 0; start < items.size(); start += perRow) {
      int rowLines = 1;
      List<Entry> row = new ArrayList<>(perRow);
      for (int col = 0; col < perRow && start + col < items.size(); col++) {
        LanguageShareItem item = items.get(start + col);
        List<String> lines = nameLines(item.name(), chars);
        rowLines = Math.max(rowLines, lines.size());
        row.add(
            new Entry(item, PAD + col * (COLUMN_WIDTH + COLUMN_GAP), width, rowTop + 14, lines));
      }
      out.addAll(row);
      rowTop += Math.max(ROW_HEIGHT, rowLines * LINE_HEIGHT + 8);
    }
    return out;
  }

  private static int bottom(List<Entry> entries, int top) {
    int bottom = top;
    for (Entry entry : entries) {
      int rowBottom =
          entry.y() - 14 + Math.max(ROW_HEIGHT, entry.nameLines().size() * LINE_HEIGHT + 8);
      bottom = Math.max(bottom, rowBottom);
    }
    return bottom;
  }

  private static List<String> nameLines(String name, int chars) {
    int length = name.codePointCount(0, name.length());
    if (length <= chars) {
      return List.of(name);
    }
    List<String> wrapped = SvgTextWrap.wrap(name, chars, MAX_NAME_LINES);
    return wrapped.isEmpty() ? List.of(name) : wrapped;
  }

  private static String message(MostUsedLanguagesModel model) {
    return switch (model.status()) {
      case COLLECTING -> "Collecting language data…";
      case EMPTY ->
          model.eligibleRepositories() == 0
              ? "No public repositories with language data"
              : "No language data in public repositories";
      default -> "No language data yet";
    };
  }

  private static String status(MostUsedLanguagesModel model) {
    List<String> marks = new ArrayList<>();
    if (model.status() == LanguagesBadgeStatus.PARTIAL) {
      marks.add(
          "Partial · "
              + model.coveredRepositories()
              + "/"
              + model.eligibleRepositories()
              + " repositories");
    }
    if (model.stale()) {
      marks.add("Outdated");
    }
    return String.join(" · ", marks);
  }
}
