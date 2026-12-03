package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.repository.OwnerAdminJdbcRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OwnerAdminService {

  private final OwnerAdminJdbcRepository ownerAdmins;
  private final UserAccountService users;

  public OwnerAdminService(OwnerAdminJdbcRepository ownerAdmins, UserAccountService users) {
    this.ownerAdmins = ownerAdmins;
    this.users = users;
  }

  public List<OwnerAdminAssignment> listForUser(long userId) {
    return ownerAdmins.listForUser(userId);
  }

  public Optional<Long> findOwnerIdByLogin(String login) {
    return ownerAdmins.findOwnerIdByLogin(login);
  }

  public Optional<OwnerAdminAssignment> findOwnerByLogin(String login) {
    return ownerAdmins.findOwnerByLogin(login);
  }

  public boolean isAdmin(long userId, long ownerId) {
    return ownerAdmins.isAdmin(userId, ownerId);
  }

  @Transactional
  public void grant(long userId, long ownerId) {
    users
        .findById(userId)
        .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
    ownerAdmins.grant(userId, ownerId);
  }

  @Transactional
  public boolean revoke(long userId, long ownerId) {
    users
        .findById(userId)
        .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
    return ownerAdmins.revoke(userId, ownerId);
  }
}
