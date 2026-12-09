package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class DemoSeedFactoryTest {

  @Test
  void createFromDataSourceWiresService() {
    DataSource dataSource = Mockito.mock(DataSource.class);
    assertThat(DemoSeedFactory.create(dataSource)).isNotNull();
  }

  @Test
  void createFromConnectionWiresService() {
    Connection connection = Mockito.mock(Connection.class);
    assertThat(DemoSeedFactory.create(connection)).isNotNull();
  }
}
