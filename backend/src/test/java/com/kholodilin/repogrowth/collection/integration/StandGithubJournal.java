package com.kholodilin.repogrowth.collection.integration;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Controllable GitHub stand with a request journal. Not a product server. Counts physical HTTP and
 * can announce a quota ban or a short fault burst (TZ §13.2 / A03 / A04 / A05).
 */
public final class StandGithubJournal {
  /** Shared by successes and bans so a deferred job retries inside the scenario window. */
  private static final Duration RESET_HORIZON = Duration.ofSeconds(180);

  private final HttpServer server;
  private final AtomicInteger core = new AtomicInteger();
  private final AtomicInteger search = new AtomicInteger();
  private final AtomicInteger graphql = new AtomicInteger();
  private final AtomicInteger other = new AtomicInteger();
  private final AtomicInteger a03Remaining = new AtomicInteger(80);
  private final AtomicInteger a03Violations = new AtomicInteger();
  private final AtomicInteger a03Refused = new AtomicInteger();
  private final AtomicInteger a03Resumed = new AtomicInteger();
  private final AtomicInteger searchBanViolations = new AtomicInteger();
  private final AtomicInteger searchRefused = new AtomicInteger();
  private final AtomicInteger searchResumed = new AtomicInteger();
  private volatile boolean a03Announced;
  private volatile boolean a03BanSeen;
  private volatile boolean searchBan;
  private volatile boolean searchBanAnnounced;
  private volatile boolean searchBanSeen;
  private volatile int faultLeft;
  private volatile int partialLeft;
  private final AtomicInteger partialGraphql = new AtomicInteger();
  private final AtomicInteger rotatedSeen = new AtomicInteger();
  private final AtomicInteger faultsServed = new AtomicInteger();
  private static final Map<String, Long> OWNER_IDS = loadOwnerIds();

  private StandGithubJournal(HttpServer server) {
    this.server = server;
  }

  public static void main(String[] args) throws Exception {
    int port = 8090;
    for (int i = 0; i < args.length; i++) {
      if ("--port".equals(args[i])) {
        port = Integer.parseInt(args[++i]);
      }
    }
    StandGithubJournal journal = start(port);
    System.out.println("journal http://127.0.0.1:" + journal.port());
    Thread.currentThread().join();
  }

  static StandGithubJournal start(int port) throws IOException {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
    StandGithubJournal journal = new StandGithubJournal(server);
    server.createContext("/", journal::handle);
    server.setExecutor(Executors.newFixedThreadPool(32));
    server.start();
    return journal;
  }

  int port() {
    return server.getAddress().getPort();
  }

  void stop() {
    server.stop(0);
  }

  int searchCount() {
    return search.get();
  }

  int searchBanViolations() {
    return searchBanViolations.get();
  }

  private void handle(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    String query = exchange.getRequestURI().getRawQuery();
    if ("/__stats".equals(path)) {
      write(
          exchange,
          200,
          "text/plain",
          "core="
              + core.get()
              + "\nsearch="
              + search.get()
              + "\ngraphql="
              + graphql.get()
              + "\nother="
              + other.get()
              + "\na03Announced="
              + a03Announced
              + "\na03Violations="
              + a03Violations.get()
              + "\na03Refused="
              + a03Refused.get()
              + "\na03Resumed="
              + a03Resumed.get()
              + "\nsearchBanAnnounced="
              + searchBanAnnounced
              + "\nsearchBanViolations="
              + searchBanViolations.get()
              + "\nsearchRefused="
              + searchRefused.get()
              + "\nsearchResumed="
              + searchResumed.get()
              + "\npartialGraphql="
              + partialGraphql.get()
              + "\nrotatedSeen="
              + rotatedSeen.get()
              + "\nfaultsServed="
              + faultsServed.get()
              + "\n");
      return;
    }
    if ("/__control".equals(path)) {
      applyControl(query);
      write(exchange, 200, "text/plain", "ok\n");
      return;
    }
    String resource = resourceOf(path);
    count(resource);
    if (faultLeft > 0 && !"search".equals(resource)) {
      faultLeft--;
      faultsServed.incrementAndGet();
      write(exchange, 503, "application/json", "{\"message\":\"stand fault\"}\n");
      return;
    }
    if ("search".equals(resource) && searchBan) {
      searchRefused.incrementAndGet();
      searchBanSeen = true;
      if (!searchBanAnnounced) {
        searchBanAnnounced = true;
      } else {
        searchBanViolations.incrementAndGet();
      }
      banned(exchange, "search");
      return;
    }
    if ("search".equals(resource) && searchBanSeen) {
      searchResumed.incrementAndGet();
    }
    String authorization = exchange.getRequestHeaders().getFirst("Authorization");
    if (authorization != null && authorization.contains("lt06-rot")) {
      rotatedSeen.incrementAndGet();
    }
    if ("graphql".equals(resource) && partialLeft > 0) {
      partialLeft--;
      partialGraphql.incrementAndGet();
      write(exchange, 200, "application/json", partialBody(requestText(exchange)), resource, 4000);
      return;
    }
    if (authorization != null && authorization.contains("a03-shared") && "core".equals(resource)) {
      if (a03Remaining.get() <= 0) {
        a03Refused.incrementAndGet();
        a03BanSeen = true;
        if (!a03Announced) {
          a03Announced = true;
        } else {
          a03Violations.incrementAndGet();
        }
        banned(exchange, "core");
        return;
      }
      if (a03BanSeen) {
        a03Resumed.incrementAndGet();
      }
      a03Remaining.decrementAndGet();
      String limited = body(path);
      if (limited == null) {
        write(exchange, 404, "application/json", "{\"message\":\"not found\"}");
        return;
      }
      // A high remaining keeps the shared budget issuing permits until the explicit 403.
      write(exchange, 200, "application/json", limited, "core", 5000);
      return;
    }
    String payload = body(path);
    if (payload == null) {
      write(exchange, 404, "application/json", "{\"message\":\"not found\"}");
      return;
    }
    // Ordinary stand responses keep a full hourly budget. A low remaining makes one
    // client with a thousand repositories hit the reserve and wait for reset.
    write(exchange, 200, "application/json", payload, resource, 500_000);
  }

  private void applyControl(String query) {
    String mode = queryParam(query, "mode");
    if ("ban-search".equals(mode)) {
      searchBan = true;
      return;
    }
    if ("ok".equals(mode)) {
      searchBan = false;
      faultLeft = 0;
      return;
    }
    if ("fault".equals(mode)) {
      faultLeft = 8;
      return;
    }
    if ("partial-graphql".equals(mode)) {
      partialLeft = 4;
      return;
    }
    if ("reset-a03".equals(mode)) {
      a03Remaining.set(80);
      return;
    }
  }

  private static String queryParam(String query, String name) {
    if (query == null) {
      return "";
    }
    for (String part : query.split("&")) {
      int eq = part.indexOf('=');
      if (eq < 0) {
        continue;
      }
      String key = URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8);
      if (name.equals(key)) {
        return URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
      }
    }
    return "";
  }

  private void count(String resource) {
    switch (resource) {
      case "search" -> search.incrementAndGet();
      case "graphql" -> graphql.incrementAndGet();
      case "core" -> core.incrementAndGet();
      default -> other.incrementAndGet();
    }
  }

  private static String resourceOf(String path) {
    if (path.startsWith("/search/")) {
      return "search";
    }
    if ("/graphql".equals(path)) {
      return "graphql";
    }
    if (path.startsWith("/repos/") || path.startsWith("/user/")) {
      return "core";
    }
    return "other";
  }

  private void banned(HttpExchange exchange, String resource) throws IOException {
    long reset = Instant.now().plusSeconds(RESET_HORIZON.getSeconds()).getEpochSecond();
    byte[] bytes =
        "{\"message\":\"stand ban\",\"documentation_url\":\"https://example.invalid\"}"
            .getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.getResponseHeaders().set("X-RateLimit-Resource", resource);
    exchange.getResponseHeaders().set("X-RateLimit-Remaining", "0");
    exchange.getResponseHeaders().set("X-RateLimit-Reset", Long.toString(reset));
    exchange.sendResponseHeaders(403, bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  private static void write(
      HttpExchange exchange, int status, String type, String body, String resource, int remaining)
      throws IOException {
    long reset = Instant.now().plusSeconds(RESET_HORIZON.getSeconds()).getEpochSecond();
    exchange.getResponseHeaders().set("X-RateLimit-Resource", resource);
    exchange.getResponseHeaders().set("X-RateLimit-Remaining", Integer.toString(remaining));
    exchange.getResponseHeaders().set("X-RateLimit-Reset", Long.toString(reset));
    write(exchange, status, type, body);
  }

  private static void write(HttpExchange exchange, int status, String type, String body)
      throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", type);
    exchange.sendResponseHeaders(status, bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  private static String requestText(HttpExchange exchange) throws IOException {
    try (InputStream input = exchange.getRequestBody()) {
      return new String(input.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static String partialBody(String request) {
    String alias = "r0";
    int at = request.indexOf(":repository");
    if (at > 0) {
      int start = at - 1;
      while (start > 0 && request.charAt(start - 1) != '{' && request.charAt(start - 1) != ' ') {
        start--;
      }
      if (start < at) {
        alias = request.substring(start, at);
      }
    }
    return "{\"data\":{\""
        + alias
        + "\":null},\"errors\":[{\"message\":\"internal error timeout\",\"path\":[\""
        + alias
        + "\"]}]}";
  }

  private static String body(String path) {
    if (path.startsWith("/search/")) {
      return searchBody();
    }
    if ("/graphql".equals(path)) {
      return "{\"data\":{\"repository\":null}}";
    }
    if (path.endsWith("/languages")) {
      return "{\"Java\":10}";
    }
    if (path.endsWith("/traffic/views")) {
      return series("views");
    }
    if (path.endsWith("/traffic/clones")) {
      return series("clones");
    }
    if (path.endsWith("/releases/latest")) {
      return "{\"id\":1,\"draft\":false,\"tag_name\":\"v0\",\"name\":\"v0\","
          + "\"html_url\":\"https://example.invalid/rel\","
          + "\"published_at\":\"2026-12-16T00:00:00Z\",\"created_at\":\"2026-12-16T00:00:00Z\"}";
    }
    if (path.endsWith("/community/profile")) {
      return "{\"files\":{}}";
    }
    if (path.contains("/contributors")
        || path.contains("/issues")
        || path.contains("/pulls")
        || path.contains("/releases")
        || path.contains("/commits")
        || path.contains("/traffic/popular/")) {
      return "[]";
    }
    if (path.startsWith("/repos/")) {
      return repositoryBody(path);
    }
    return null;
  }

  private static String series(String field) {
    return "{\""
        + field
        + "\":[{\"timestamp\":\"2026-12-16T00:00:00Z\",\"count\":3,\"uniques\":2}]}";
  }

  private static String searchBody() {
    return "{\"total_count\":1,\"incomplete_results\":false,\"items\":["
        + repositoryJson(910000000001L, "stand", "listed")
        + "]}";
  }

  private static String repositoryBody(String path) {
    String trimmed = path.substring("/repos/".length());
    int slash = trimmed.indexOf('/');
    if (slash < 0) {
      return null;
    }
    String owner = decode(trimmed.substring(0, slash));
    String rest = trimmed.substring(slash + 1);
    int next = rest.indexOf('/');
    if (next >= 0) {
      return null;
    }
    String name = decode(rest);
    long id = 1L;
    if (name.startsWith("r")) {
      try {
        id = Long.parseLong(name.substring(1));
      } catch (NumberFormatException ignored) {
        id = 1L;
      }
    }
    return repositoryJson(id, owner, name);
  }

  private static String repositoryJson(long id, String owner, String name) {
    String full = owner + "/" + name;
    return "{"
        + "\"id\":"
        + id
        + ",\"name\":"
        + quote(name)
        + ",\"full_name\":"
        + quote(full)
        + ",\"private\":false,\"visibility\":\"public\",\"fork\":false,\"archived\":false,"
        + "\"stargazers_count\":7,\"subscribers_count\":2,\"forks_count\":1,\"open_issues_count\":0,"
        + "\"owner\":{\"login\":"
        + quote(owner)
        + ",\"id\":"
        + ownerId(owner)
        + ",\"type\":\"User\"}"
        + "}";
  }

  /**
   * The stand seed gives each login its own GitHub id. A payload that reuses id 1 for every login
   * collides with {@code uq_github_owner_login_ci} when STATS upserts the owner.
   */
  private static long ownerId(String login) {
    Long id = OWNER_IDS.get(login.toLowerCase(Locale.ROOT));
    return id == null ? 1L : id;
  }

  private static Map<String, Long> loadOwnerIds() {
    Map<String, Long> ids = new HashMap<>();
    String path = System.getenv("RGM_LT_OWNERS");
    if (path == null || path.isBlank()) {
      return ids;
    }
    try {
      for (String line : Files.readAllLines(Path.of(path))) {
        int tab = line.indexOf('\t');
        if (tab <= 0) {
          continue;
        }
        ids.put(
            line.substring(0, tab).toLowerCase(Locale.ROOT),
            Long.parseLong(line.substring(tab + 1).trim()));
      }
    } catch (IOException | RuntimeException ex) {
      System.err.println("owner map not loaded: " + ex.getMessage());
    }
    return ids;
  }

  private static String quote(String text) {
    return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }

  private static String decode(String value) {
    return URLDecoder.decode(value, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
  }
}
