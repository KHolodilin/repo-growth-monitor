package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@Service
public class RepositoryBadgeSvgRenderer implements SvgBadgeRenderer {
  private final StatisticsCardSvgRenderer cards;
  private final CompactBadgeSvgRenderer compact;

  @Override
  public BadgeType type() {
    return BadgeType.REPOSITORY;
  }

  @Override
  public String render(BadgeRenderModel model) {
    if (model instanceof CompactBadgeModel) {
      return compact.render(model);
    }
    if (model instanceof StatisticsCardModel) {
      return cards.render(model);
    }
    throw new IllegalArgumentException("Unsupported repository render model");
  }
}
