package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.repository.OwnerDirectoryReadModel;
import com.kholodilin.repogrowth.catalog.repository.PublicHtmlJdbcRepository;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Catalog owner-directory reads for the resource API. */
@Service
public class OwnerDirectoryService {

  public record OwnerRow(long ownerId, String login, List<Long> repositoryIds) {}

  public record DirectoryPage(List<Map<String, Object>> items, String nextCursor) {}

  private final OwnerDirectoryReadModel readModel;
  private final PublicHtmlJdbcRepository htmlReads;
  private final PublicationSettings settings;

  public OwnerDirectoryService(
      OwnerDirectoryReadModel readModel,
      PublicHtmlJdbcRepository htmlReads,
      PublicationSettings settings) {
    this.readModel = readModel;
    this.htmlReads = htmlReads;
    this.settings = settings;
  }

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
    List<Map<String, Object>> page = more ? rows.subList(0, pageSize) : rows;
    List<Map<String, Object>> safe = page.stream().map(this::stringifyIds).toList();
    return new DirectoryPage(safe, more ? Long.toString(offset + pageSize) : null);
  }

  private Map<String, Object> stringifyIds(Map<String, Object> row) {
    Map<String, Object> copy = new LinkedHashMap<>(row);
    Object ownerId = copy.get("ownerId");
    if (ownerId != null) {
      copy.put("ownerId", ownerId.toString());
    }
    return copy;
  }
}
