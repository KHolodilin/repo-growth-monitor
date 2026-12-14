package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.model.PublishedOwnerDirectoryRow;
import com.kholodilin.repogrowth.catalog.repository.OwnerDirectoryReadModel;
import com.kholodilin.repogrowth.catalog.repository.PublicHtmlJdbcRepository;
import com.kholodilin.repogrowth.catalog.util.OwnerDirectorySort;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Catalog owner-directory reads for the resource API. */
@RequiredArgsConstructor
@Service
public class OwnerDirectoryService {

  public record OwnerRow(long ownerId, String login, List<Long> repositoryIds) {}

  public record DirectoryPage(List<PublishedOwnerDirectoryRow> items, String nextCursor) {}

  private final OwnerDirectoryReadModel readModel;
  private final PublicHtmlJdbcRepository htmlReads;
  private final PublicationSettings settings;

  public List<OwnerRow> list(String exactLogin) {
    return readModel.list(exactLogin).stream()
        .map(row -> new OwnerRow(row.ownerId(), row.login(), row.repositoryIds()))
        .toList();
  }

  /** Published owners directory with sort/offset for the landing page. */
  public DirectoryPage directory(String sort, String order, long offset, int size) {
    String column = OwnerDirectorySort.column(sort, order, offset);
    int pageSize = OwnerDirectorySort.pageSize(size);
    var rows =
        htmlReads.ownersDirectory(
            column,
            order,
            offset,
            pageSize + 1,
            settings.verificationMaxAge().toMillis(),
            PublicRoutes.RESERVED);
    boolean more = rows.size() > pageSize;
    List<PublishedOwnerDirectoryRow> page = more ? rows.subList(0, pageSize) : rows;
    return new DirectoryPage(List.copyOf(page), more ? Long.toString(offset + pageSize) : null);
  }
}
