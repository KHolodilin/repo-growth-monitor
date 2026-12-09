package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import org.springframework.stereotype.Service;

@Service
public class ViewCounterSvgRenderer implements SvgBadgeRenderer {
  @Override
  public BadgeType type() {
    return BadgeType.VIEW_COUNTER;
  }

  @Override
  public String render(BadgeRenderModel model) {
    if (!(model instanceof ViewCounterModel counter)) {
      throw new IllegalArgumentException("ViewCounterModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(counter.theme());
    String value = NumberFormat.formatExact(counter.count());
    int width = Math.max(140, 40 + counter.label().length() * 7 + value.length() * 8);
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\""
        + width
        + "\" height=\"28\" viewBox=\"0 0 "
        + width
        + " 28\"><rect width=\"100%\" height=\"100%\" rx=\"6\" fill=\""
        + colors.background()
        + "\" stroke=\""
        + colors.border()
        + "\"/><text x=\"12\" y=\"18\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\""
        + colors.muted()
        + "\">"
        + SvgEscape.text(counter.label())
        + "</text><text x=\""
        + (width - 12)
        + "\" y=\"18\" text-anchor=\"end\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" font-weight=\"600\" fill=\""
        + colors.value()
        + "\">"
        + SvgEscape.text(value)
        + "</text></svg>";
  }
}
