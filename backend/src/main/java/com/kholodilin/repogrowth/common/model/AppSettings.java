package com.kholodilin.repogrowth.common.model;

/** Plain application settings (timezone and public URLs). */
public record AppSettings(String timezone, String baseUrl, String siteDomain) {}
