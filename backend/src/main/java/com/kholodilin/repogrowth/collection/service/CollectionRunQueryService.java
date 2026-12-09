package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.repository.CollectionRunJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.CollectionRunResponses.CollectionRunResponse;
import java.util.Set;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;

/** Resource reads for collection runs. */
@RequiredArgsConstructor
@Service
public class CollectionRunQueryService {

  private final CollectionRunJdbcRepository runs;
  private final CollectionRunMapper mapper;
  private final RepositoryService repositories;

  public CollectionRunResponse get(long id, Set<Long> administeredOwners) {
    var run =
        runs.findById(id).orElseThrow(() -> ApiException.notFound("Collection run not found"));
    if (!administeredOwners.contains(repositories.get(run.repositoryId()).ownerId())) {
      throw ApiException.notFound("Collection run not found");
    }
    return mapper.toResponse(mapper.toView(run));
  }
}
