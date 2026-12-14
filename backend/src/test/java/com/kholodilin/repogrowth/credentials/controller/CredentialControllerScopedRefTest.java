package com.kholodilin.repogrowth.credentials.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.ErrorCode;
import org.junit.jupiter.api.Test;

class CredentialControllerScopedRefTest {

  @Test
  void rejectsOwnerAndUserVaultRefs() {
    assertThatThrownBy(() -> CredentialController.rejectScopedVaultRefs("owner-12"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.FORBIDDEN);
    assertThatThrownBy(() -> CredentialController.rejectScopedVaultRefs("user-9"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.FORBIDDEN);
  }

  @Test
  void allowsInstallLevelRefs() {
    CredentialController.rejectScopedVaultRefs("other");
    CredentialController.rejectScopedVaultRefs("mock-github");
    CredentialController.rejectScopedVaultRefs(null);
  }
}
