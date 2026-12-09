package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;

/** Thread-bound GitHub request context for one {@link GitHubRequestLimiter#withRequest} call. */
record GitHubRequestScope(String origin, JobRequest job, String resource) {}
