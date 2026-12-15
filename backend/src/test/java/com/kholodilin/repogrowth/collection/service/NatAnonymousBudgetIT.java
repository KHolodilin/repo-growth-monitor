package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.collection.util.QuotaIdentityPolicy;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT14-shaped: NAT egress groups map to one anonymous budget row; distinct classified principals
 * stay separate.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.nodes[0].key=collector-it-1",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://collector-it-1.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].resolve-token=test-resolve-token-0123456789abcdef"
    })
class NatAnonymousBudgetIT extends AbstractPostgresTest {

  @Autowired JdbcTemplate jdbc;

  @Test
  void sharedNatKeyUsesOneBudgetRow() {
    String natA = QuotaIdentityPolicy.forAnonymousEgress("nat-east-1a");
    String natB = QuotaIdentityPolicy.forAnonymousEgress("nat-east-1a");
    String user = QuotaIdentityPolicy.forUser(4242L);
    assertThat(natA).isEqualTo(natB);

    jdbc.update(
        "INSERT INTO github_budget(identity_key,resource,remaining,reset_at,next_request_at) VALUES (?,?,100,now()+interval '1 hour',now()) ON CONFLICT DO NOTHING",
        natA,
        "core");
    jdbc.update(
        "INSERT INTO github_budget(identity_key,resource,remaining,reset_at,next_request_at) VALUES (?,?,100,now()+interval '1 hour',now()) ON CONFLICT DO NOTHING",
        user,
        "core");

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM github_budget WHERE identity_key=?", Long.class, natA))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM github_budget WHERE identity_key=?", Long.class, user))
        .isEqualTo(1);
  }
}
