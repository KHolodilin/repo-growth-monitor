package com.kholodilin.collector.repository;

import java.util.UUID;

record InMemoryJobAttemptKey(String origin, UUID attemptId) {}
