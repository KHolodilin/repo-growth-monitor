package com.kholodilin.repogrowth.events.model;

/** Actor observed on a GitHub issue or pull (login + account type). */
public record ActivityActor(String login, String type) {}
