package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class GitHubBudgetDiagnosticsService {
  private final GitHubBudgetJdbcRepository budget;

  public List<Map<String, Object>> budgets() {
    return budget.listBudgets();
  }
}
