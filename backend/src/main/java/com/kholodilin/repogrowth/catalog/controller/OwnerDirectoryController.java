package com.kholodilin.repogrowth.catalog.controller;

import com.kholodilin.repogrowth.catalog.model.PublishedOwnerDirectoryRow;
import com.kholodilin.repogrowth.catalog.service.CatalogResourceAccess;
import com.kholodilin.repogrowth.catalog.service.OwnerDirectoryService;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.catalog.util.OwnerDirectoryPaging;
import com.kholodilin.repogrowth.common.api.ApiSurface;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Catalog owner directory ({@link ApiSurface#RESOURCE}). Exact {@code login} supports F5; {@code
 * sort}/{@code order}/{@code after} serves the published landing directory.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1")
public class OwnerDirectoryController {

  public record OwnerCard(String ownerId, String login) {}

  /**
   * Published directory item; {@code ownerId} is a string so JavaScript clients keep 64-bit ids.
   */
  public record DirectoryItem(
      String ownerId,
      String login,
      String type,
      String canonicalPath,
      long repositories,
      Long stars,
      Long forks,
      Long watchers,
      Boolean complete,
      Long contributors,
      Boolean contributorsComplete) {
    static DirectoryItem from(PublishedOwnerDirectoryRow row) {
      return new DirectoryItem(
          Long.toString(row.ownerId()),
          row.login(),
          row.type(),
          row.canonicalPath(),
          row.repositories(),
          row.stars(),
          row.forks(),
          row.watchers(),
          row.complete(),
          row.contributors(),
          row.contributorsComplete());
    }
  }

  public record DirectoryPage(List<DirectoryItem> items, String nextCursor) {}

  private final CatalogResourceAccess access;
  private final OwnerDirectoryService readModel;

  @GetMapping("/owners")
  public Object owners(
      @RequestParam(required = false) String login,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) String sort,
      @RequestParam(defaultValue = "desc") String order,
      @RequestParam(defaultValue = "0") long after,
      @RequestParam(defaultValue = "20") int limit) {
    if (sort != null && !sort.isBlank() && (login == null || login.isBlank())) {
      OwnerDirectoryService.DirectoryPage page = readModel.directory(sort, order, after, limit);
      return new DirectoryPage(
          page.items().stream().map(DirectoryItem::from).toList(), page.nextCursor());
    }
    return OwnerDirectoryPaging.page(visibleOwners(login), cursor, limit);
  }

  private List<OwnerCard> visibleOwners(String login) {
    List<OwnerDirectoryService.OwnerRow> rows = readModel.list(login);
    List<OwnerCard> visible = new ArrayList<>();
    for (OwnerDirectoryService.OwnerRow row : rows) {
      List<Long> readable =
          access.filterReadable(row.repositoryIds(), PublicationAccess.Module.DASHBOARD);
      if (readable.isEmpty()) {
        continue;
      }
      visible.add(new OwnerCard(Long.toString(row.ownerId()), row.login()));
    }
    return visible;
  }
}
