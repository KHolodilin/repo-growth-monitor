package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.repository.CollectionRunJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.CollectionRunResponses.CollectionRunResponse;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Resource reads for collection runs. */
@Service
public class CollectionRunQueryService {

  private final CollectionRunJdbcRepository runs;
  private final CollectionRunMapper mapper;
  private final RepositoryService repositories;

  public CollectionRunQueryService(
      CollectionRunJdbcRepository runs,
      CollectionRunMapper mapper,
      RepositoryService repositories) {
    this.runs = runs;
    this.mapper = mapper;
    this.repositories = repositories;
  }

  public CollectionRunResponse get(long id, Set<Long> administeredOwners) {
    var run =
        runs.findById(id).orElseThrow(() -> ApiException.notFound("Collection run not found"));
    if (!administeredOwners.contains(repositories.get(run.repositoryId()).ownerId())) {
      throw ApiException.notFound("Collection run not found");
    }
    return mapper.toResponse(mapper.toView(run));
  }
}
