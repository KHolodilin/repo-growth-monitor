package com.kholodilin.repogrowth.collection.model;

import java.time.LocalDate;

/** RUNNING legacy run with no open orchestration tasks left. */
public record OrphanLegacyRunRow(long id, long repositoryId, LocalDate businessDate) {}
