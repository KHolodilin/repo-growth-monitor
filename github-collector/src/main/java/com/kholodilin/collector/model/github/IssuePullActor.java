package com.kholodilin.collector.model.github;

/** Actor login/type extracted from an issue or pull observation row. */
public record IssuePullActor(String login, String type) {}
