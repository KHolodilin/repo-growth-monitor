package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import java.util.List;
import com.kholodilin.repogrowth.badges.service.render.StatisticsCardLayout;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;

/** Header presence and text for statistics card layout. */
public final class StatisticsCardHeader {
  private StatisticsCardHeader() {}

  public record Info(boolean hasOwner, boolean hasRepo, String repoText, String periodLabel) {}

  public static Info of(StatisticsCardModel card) {
    boolean hasOwner =
        card.showOwner() && card.ownerLogin() != null && !card.ownerLogin().isBlank();
    boolean hasRepo = card.repositoryName() != null && !card.repositoryName().isBlank();
    return new Info(hasOwner, hasRepo, repoText(card, hasRepo), periodLabel(card));
  }

  private static String repoText(StatisticsCardModel card, boolean hasRepo) {
    if (!hasRepo) {
      return "";
    }
    List<String> repoLines =
        SvgTextWrap.wrap(card.repositoryName(), StatisticsCardLayout.REPO_CHARS, 1);
    return repoLines.isEmpty() ? "" : repoLines.getFirst();
  }

  private static String periodLabel(StatisticsCardModel card) {
    if (card.periodWire() == null || card.periodWire().isBlank()) {
      return "";
    }
    return BadgeRenderModelFactory.periodLabelFromWire(card.periodWire());
  }
}
