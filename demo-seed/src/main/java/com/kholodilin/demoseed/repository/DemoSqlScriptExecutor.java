package com.kholodilin.demoseed.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptException;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

/**
 * Applies one classpath SQL script at a time with {@link ResourceDatabasePopulator}. Does not
 * discover or order fixture files. Uses the Spring-managed transaction connection when active.
 */
@Slf4j
@Repository
public class DemoSqlScriptExecutor {

  private final DataSource dataSource;
  private final String bootstrapDir;
  private final String fixturesDir;

  /** Boot injects {@code DataSource} and {@code demo-seed.bootstrap-dir} / {@code fixtures-dir}. */
  @Autowired
  public DemoSqlScriptExecutor(
      DataSource dataSource,
      @Value("${demo-seed.bootstrap-dir:fixtures/bootstrap/}") String bootstrapDir,
      @Value("${demo-seed.fixtures-dir:fixtures/demo/}") String fixturesDir) {
    this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    this.bootstrapDir = DemoSqlClasspath.normalizeDir(bootstrapDir);
    this.fixturesDir = DemoSqlClasspath.normalizeDir(fixturesDir);
  }

  /**
   * Executes one bootstrap classpath script via {@link ResourceDatabasePopulator}.
   *
   * <p>Uses {@link ScriptUtils#EOF_STATEMENT_SEPARATOR} so PostgreSQL {@code DO $$ … $$} bodies
   * that contain {@code ;} are not split by Spring's default separator.
   */
  @Transactional(rollbackFor = Exception.class)
  public void executeBootstrapScript(String fileName) throws SQLException {
    executeScript(
        new ClassPathResource(DemoSqlClasspath.classpathChild(bootstrapDir, fileName)), fileName);
  }

  /** Executes one fixtures classpath script. */
  @Transactional(rollbackFor = Exception.class)
  public void executeFixtureScript(String fileName) throws SQLException {
    executeScript(
        new ClassPathResource(DemoSqlClasspath.classpathChild(fixturesDir, fileName)), fileName);
  }

  public void executeScript(Resource script, String scriptName) throws SQLException {
    String name = StringUtils.hasText(scriptName) ? scriptName : String.valueOf(script);
    log.info("SQL script start: {}", name);
    log.debug("SQL script resource: {}", script);
    if (log.isDebugEnabled()) {
      log.debug("SQL script body ({}):\n{}", name, readResource(script));
    }
    Connection connection = DataSourceUtils.getConnection(dataSource);
    try {
      ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
      populator.setSeparator(ScriptUtils.EOF_STATEMENT_SEPARATOR);
      populator.addScript(script);
      populator.populate(connection);
      log.info("SQL script finish: {}", name);
    } catch (ScriptException ex) {
      log.error("SQL script failed: {}", name, ex);
      throw new SQLException("Failed in " + name + ": " + ex.getMessage(), ex);
    } catch (RuntimeException ex) {
      log.error("SQL script failed: {}", name, ex);
      throw ex;
    } finally {
      DataSourceUtils.releaseConnection(connection, dataSource);
    }
  }

  private static String readResource(Resource resource) {
    try {
      return StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new IllegalStateException("Could not read " + resource, ex);
    }
  }
}
