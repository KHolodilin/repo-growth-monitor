package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;

public record ViewCounterModel(BadgeTheme theme, String label, long count)
    implements BadgeRenderModel {}
