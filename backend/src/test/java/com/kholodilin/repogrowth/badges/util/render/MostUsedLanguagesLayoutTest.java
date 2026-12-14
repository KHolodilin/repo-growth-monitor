package com.kholodilin.repogrowth.badges.util.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.LanguagesBadgeStatus;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesModel;
import java.util.List;
import org.junit.jupiter.api.Test;

class MostUsedLanguagesLayoutTest {

  @Test
  void blankOwnerLoginDoesNotReserveAnOwnerRow() {
    MostUsedLanguagesLayout.Layout layout =
        MostUsedLanguagesLayout.measure(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "   ",
                true,
                "",
                "",
                List.of(new LanguageShareItem("Go", "#00add8", 10, 1.0, 10_000)),
                null,
                1,
                1,
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(layout.ownerY()).isZero();
  }

  @Test
  void wrapFallbackKeepsTheOriginalNameWhenWhitespaceCannotBePacked() {
    String blankLong = " ".repeat(40);
    MostUsedLanguagesLayout.Layout layout =
        MostUsedLanguagesLayout.measure(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "octo",
                true,
                "",
                "",
                List.of(new LanguageShareItem(blankLong, "#00add8", 10, 1.0, 10_000)),
                null,
                1,
                1,
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(layout.twoColumn()).isFalse();
    assertThat(layout.entries()).hasSize(1);
    assertThat(layout.entries().getFirst().nameLines()).containsExactly(blankLong);
  }
}
