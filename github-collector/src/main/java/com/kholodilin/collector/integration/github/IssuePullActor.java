package com.kholodilin.collector.integration.github;

final class IssuePullActor {
  final String login;
  final String type;

  IssuePullActor(String login, String type) {
    this.login = login;
    this.type = type;
  }
}
