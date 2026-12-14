package com.kholodilin.collector.model;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;

/** Thread-bound request context for one limited outbound call (origin, job, resource). */
public record GitHubRequestScope(String origin, JobRequest job, String resource) {}
