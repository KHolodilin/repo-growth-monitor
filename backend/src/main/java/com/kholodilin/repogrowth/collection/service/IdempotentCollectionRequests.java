package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.idempotency.*;
import com.kholodilin.idempotency.exception.IdempotencyConflictException;
import com.kholodilin.idempotency.model.IdempotencyKey;
import com.kholodilin.repogrowth.collection.model.CollectionRequestCommandBinding;
import com.kholodilin.repogrowth.collection.repository.CollectionRequestCommandJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.util.ScopedIdempotency;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class IdempotentCollectionRequests {
  private final CollectionRequestService service;

  @Qualifier("rgmIdempotency")
  private final IdempotencyService idempotency;

  private final TransactionTemplate tx;
  private final UserAccountService users;
  private final CollectionRequestCommandJdbcRepository commands;

  public CollectionRequestService.Created create(
      long actorId, String key, long repositoryId, LocalDate date) {
    return tx.execute(status -> {
      // Revalidate authority before even looking at a replay, including after account revocation.
      if (!users.canMutate(users.findById(actorId).orElse(null)))
        throw ApiException.forbidden("ADMIN role required");
      String scoped = ScopedIdempotency.key("user:" + actorId, key);
      return idempotency
          .operation("CREATE_COLLECTION_REQUEST")
          .key(scoped)
          .request(Map.of("repositoryId", repositoryId))
          .execute(
              CollectionRequestService.Created.class,
              () -> {
                var bindings = commands.findBinding(scoped);
                if (!bindings.isEmpty()) {
                  CollectionRequestCommandBinding binding = bindings.getFirst();
                  if (binding.repositoryId() != repositoryId)
                    throw new IdempotencyConflictException(
                        new IdempotencyKey("CREATE_COLLECTION_REQUEST", scoped),
                        "retained-target",
                        "different-target");
                  long request = binding.requestId();
                  return ExecutionResult.success(
                      new CollectionRequestService.Created(
                          binding.publicId(),
                          commands.taskPublicIds(request),
                          binding.coalesced()));
                }
                var created = service.manual(repositoryId, date);
                commands.insertBinding(
                    scoped, actorId, repositoryId, created.coalesced(), created.requestId());
                return ExecutionResult.success(created);
              })
          .valueOrThrow();
    });
  }
}
