package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import java.util.List;

public record MostUsedLanguagesModel(
    BadgeTheme theme,
    String title,
    String ownerLogin,
    boolean showOwner,
    String brandHref,
    String dataDate,
    List<LanguageShareItem> languages,
    LanguageShareItem other,
    int coveredRepositories,
    int eligibleRepositories,
    LanguagesBadgeStatus status,
    boolean stale)
    implements BadgeRenderModel {

  public static final String TITLE = "Most used languages";

  public MostUsedLanguagesModel {
    languages = languages == null ? List.of() : List.copyOf(languages);
    title = title == null || title.isBlank() ? TITLE : title;
    ownerLogin = ownerLogin == null ? "" : ownerLogin;
    brandHref = brandHref == null ? "" : brandHref;
    dataDate = dataDate == null ? "" : dataDate;
    status = status == null ? LanguagesBadgeStatus.COLLECTING : status;
  }

  public boolean hasData() {
    return !languages.isEmpty();
  }
}
