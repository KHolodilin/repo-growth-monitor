package com.kholodilin.repogrowth.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.catalog.util.OwnerDirectorySort;
import com.kholodilin.repogrowth.common.api.ApiException;
import org.junit.jupiter.api.Test;

class OwnerDirectorySortTest {
  @Test
  void resolvesKnownSortColumns() {
    assertThat(OwnerDirectorySort.column("owner", "asc", 0)).isEqualTo("login");
    assertThat(OwnerDirectorySort.column("stars", "desc", 10)).isEqualTo("stars");
    assertThat(OwnerDirectorySort.pageSize(20)).isEqualTo(20);
  }

  @Test
  void rejectsInvalidPagination() {
    assertThatThrownBy(() -> OwnerDirectorySort.column("nope", "asc", 0))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> OwnerDirectorySort.column("owner", "sideways", 0))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> OwnerDirectorySort.pageSize(0)).isInstanceOf(ApiException.class);
  }
}
