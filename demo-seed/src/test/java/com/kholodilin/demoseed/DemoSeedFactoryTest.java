package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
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

  @Test
  void createUsesProvidedPropertiesFixturesDir() {
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setFixturesDir("fixtures/demo");
    DataSource dataSource = Mockito.mock(DataSource.class);
    assertThat(DemoSeedFactory.create(dataSource, properties)).isNotNull();
  }
}
