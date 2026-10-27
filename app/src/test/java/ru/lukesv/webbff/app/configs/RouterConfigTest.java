package ru.lukesv.webbff.app.configs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;
import redis.clients.jedis.RedisClient;
import ru.lukesv.auth.shared.constants.CookieNames;
import ru.lukesv.auth.shared.constants.RedisKeys;
import ru.lukesv.webbff.app.configs.FakeDownstream.RecordedRequest;
import tools.jackson.databind.ObjectMapper;

/**
 * Сквозные тесты маршрута API: настоящий redis в контейнере и {@link FakeDownstream} вместо
 * нижестоящего сервиса.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RouterConfigTest {
  // region Constants

  private static final String REDIS_USER = "test";

  private static final String REDIS_PASSWORD = "test_password";

  private static final String USER_SESSION_ID = "user_session_id";

  private static final String ACCESS_TOKEN = "secret_access_token";

  private static final Duration READ_TIMEOUT = Duration.ofSeconds(1);

  /** Код ошибки недоступности сервиса из каталога ошибок service-starter. */
  private static final String SERVICE_UNAVAILABLE_ERROR_CODE = "001.0012";

  /** Код ошибки отклонённого запроса из каталога ошибок service-starter. */
  private static final String REQUEST_REJECTED_ERROR_CODE = "001.0013";

  private static final String SEC_FETCH_SITE = "Sec-Fetch-Site";

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  private static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse("redis:8.6.3"))
          .withExposedPorts(6379)
          .withCommand(
              "redis-server",
              "--user",
              "default",
              "off",
              "--user",
              REDIS_USER,
              "on",
              ">" + REDIS_PASSWORD,
              "~*",
              "&*",
              "+@all");

  private static final FakeDownstream DOWNSTREAM = createDownstream();

  static {
    REDIS.start();
  }

  // endregion
  // region Fields

  private final HttpClient httpClient =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  @LocalServerPort private int port;

  @Autowired private RedisClient redisClient;

  // endregion
  // region Configuration

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    DOWNSTREAM.registerRouteProperties(registry);
    registry.add("ru.lukesv.redis.host", REDIS::getHost);
    registry.add("ru.lukesv.redis.port", () -> REDIS.getMappedPort(6379));
    registry.add("ru.lukesv.redis.database", () -> 0);
    registry.add("ru.lukesv.redis.user", () -> REDIS_USER);
    registry.add("ru.lukesv.redis.password", () -> REDIS_PASSWORD);
    // Клиент теста (loopback) не является доверенным прокси
    registry.add("spring.cloud.gateway.server.webmvc.trusted-proxies", () -> "10\\.0\\.0\\.1");
    // Короче значения по умолчанию, чтобы тест таймаута не ждал долго
    registry.add("spring.http.clients.read-timeout", () -> READ_TIMEOUT.toMillis() + "ms");
  }

  @BeforeEach
  void resetState() {
    this.redisClient.flushDB();
    DOWNSTREAM.reset();
  }

  @AfterAll
  static void stopDownstream() {
    DOWNSTREAM.close();
  }

  // endregion
  // region Test sources

  /**
   * Сессии, которые не удаётся прочитать. Значения токена попали бы в сообщение исключения, если бы
   * оно логировалось.
   */
  private static Stream<Arguments> unreadableUserSessions() {
    String futureDate = Instant.now().plus(Duration.ofMinutes(5)).toString();
    return Stream.of(
        Arguments.argumentSet(
            "без даты истечения access токена", "{\"accessToken\":\"" + ACCESS_TOKEN + "\"}"),
        Arguments.argumentSet(
            "без access токена", "{\"accessTokenExpiresDate\":\"" + futureDate + "\"}"),
        Arguments.argumentSet(
            "access токен null",
            "{\"accessToken\":null,\"accessTokenExpiresDate\":\"" + futureDate + "\"}"),
        Arguments.argumentSet(
            "дата не парсится",
            "{\"accessToken\":\"x\",\"accessTokenExpiresDate\":\"" + ACCESS_TOKEN + "\"}"),
        Arguments.argumentSet("не JSON", ACCESS_TOKEN + "{"));
  }

  // endregion
  // region Tests

  @Test
  @DisplayName("Запрос с действующей сессией проксируется с access токеном и без кук")
  void api_activeSession_proxiesWithBearerTokenAndWithoutCookies() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response =
        this.send(
            this.request("/api/v1/items?page=2&size=10")
                .header("Cookie", CookieNames.USER_SESSION_ID + "=" + USER_SESSION_ID)
                .header("Cookie", "theme=dark")
                .GET()
                .build());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).isEqualTo(FakeDownstream.RESPONSE_BODY);
    assertThat(response.headers().firstValue(FakeDownstream.RESPONSE_HEADER_NAME))
        .hasValue(FakeDownstream.RESPONSE_HEADER_VALUE);
    assertThat(DOWNSTREAM.getRequests())
        .singleElement()
        .satisfies(
            (RecordedRequest request) -> {
              assertThat(request.method()).isEqualTo("GET");
              assertThat(request.uri()).isEqualTo("/api/v1/items?page=2&size=10");
              assertThat(request.header("Authorization")).isEqualTo("Bearer " + ACCESS_TOKEN);
              assertThat(request.header("Cookie")).isNull();
            });
  }

  @Test
  @DisplayName("X-Forwarded-* и Forwarded от недоверенного клиента заменяются значениями шлюза")
  void api_untrustedClientForwardedHeaders_areReplaced() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response =
        this.send(
            this.requestWithSession("/api/v1/items")
                .header("X-Forwarded-For", "203.0.113.1")
                .header("X-Forwarded-Host", "evil.test")
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Port", "443")
                .header("Forwarded", "for=203.0.113.1;host=evil.test;proto=https")
                .GET()
                .build());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(DOWNSTREAM.getRequests())
        .singleElement()
        .satisfies(
            (RecordedRequest request) -> {
              assertThat(request.headerValues("X-Forwarded-For")).containsExactly("127.0.0.1");
              assertThat(request.headerValues("X-Forwarded-Host"))
                  .containsExactly("localhost:" + this.port);
              assertThat(request.headerValues("X-Forwarded-Proto")).containsExactly("http");
              assertThat(request.headerValues("X-Forwarded-Port"))
                  .containsExactly(String.valueOf(this.port));
              assertThat(request.headerValues("Forwarded"))
                  .singleElement()
                  .asString()
                  .contains("for=\"127.0.0.1:")
                  .doesNotContain("203.0.113.1", "evil.test");
            });
  }

  @Test
  @DisplayName("Хедер Authorization клиента заменяется access токеном сессии")
  void api_clientAuthorizationHeader_isReplaced() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response =
        this.send(
            this.requestWithSession("/api/v1/items")
                .header("Authorization", "Bearer forged_token")
                .GET()
                .build());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(DOWNSTREAM.getRequests())
        .singleElement()
        .satisfies(
            (RecordedRequest request) ->
                assertThat(request.headerValues("Authorization"))
                    .containsExactly("Bearer " + ACCESS_TOKEN));
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
  @DisplayName("Запрос с телом проксируется с методом и телом без изменений")
  void api_requestWithBody_proxiesMethodAndBody(String method) throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));
    String body = "{\"name\":\"item\"}";

    HttpResponse<String> response =
        this.send(
            this.requestWithSession("/api/v1/items/42")
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(DOWNSTREAM.getRequests())
        .singleElement()
        .satisfies(
            (RecordedRequest request) -> {
              assertThat(request.method()).isEqualTo(method);
              assertThat(request.uri()).isEqualTo("/api/v1/items/42");
              assertThat(request.body()).isEqualTo(body);
              assertThat(request.header("Authorization")).isEqualTo("Bearer " + ACCESS_TOKEN);
            });
  }

  @Test
  @DisplayName("Статус ошибки нижестоящего сервиса возвращается клиенту как есть")
  void api_downstreamError_returnsDownstreamStatus() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));
    DOWNSTREAM.setResponseStatus(409);

    HttpResponse<String> response =
        this.send(this.requestWithSession("/api/v1/items").GET().build());

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(response.body()).isEqualTo(FakeDownstream.RESPONSE_BODY);
  }

  @Test
  @DisplayName("Обрыв соединения нижестоящим сервисом возвращает 502 с кодом недоступности")
  void api_downstreamDropsConnection_returns502() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));
    DOWNSTREAM.setDropConnection(true);

    HttpResponse<String> response =
        this.send(this.requestWithSession("/api/v1/items").GET().build());

    assertThat(response.statusCode()).isEqualTo(502);
    assertThat(errorCode(response)).isEqualTo(SERVICE_UNAVAILABLE_ERROR_CODE);
  }

  @Test
  @DisplayName("Таймаут ответа нижестоящего сервиса возвращает 504 с кодом недоступности")
  void api_downstreamTimesOut_returns504() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));
    DOWNSTREAM.setResponseDelay(READ_TIMEOUT.multipliedBy(3));

    HttpResponse<String> response =
        this.send(this.requestWithSession("/api/v1/items").GET().build());

    assertThat(response.statusCode()).isEqualTo(504);
    assertThat(errorCode(response)).isEqualTo(SERVICE_UNAVAILABLE_ERROR_CODE);
  }

  @Test
  @DisplayName("Запрос без куки сессии возвращает 401 и не проксируется")
  void api_noSessionCookie_returns401() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response =
        this.send(this.request("/api/v1/items").header("Cookie", "theme=dark").GET().build());

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(DOWNSTREAM.getRequests()).isEmpty();
  }

  @Test
  @DisplayName("Запрос с неизвестной сессией возвращает 401 и не проксируется")
  void api_unknownSession_returns401() throws Exception {
    HttpResponse<String> response =
        this.send(this.requestWithSession("/api/v1/items").GET().build());

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(DOWNSTREAM.getRequests()).isEmpty();
  }

  @Test
  @DisplayName("Запрос с истёкшим access токеном возвращает 401 и не проксируется")
  void api_expiredAccessToken_returns401() throws Exception {
    this.saveUserSession(Instant.now().minus(Duration.ofSeconds(1)));

    HttpResponse<String> response =
        this.send(this.requestWithSession("/api/v1/items").GET().build());

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(DOWNSTREAM.getRequests()).isEmpty();
  }

  @ParameterizedTest
  @MethodSource("unreadableUserSessions")
  @ExtendWith(OutputCaptureExtension.class)
  @DisplayName("Запрос с нечитаемой сессией возвращает 401, не логируя её содержимое")
  void api_unreadableSession_returns401WithoutLoggingSession(
      String userSession, CapturedOutput output) throws Exception {
    this.redisClient.hset(RedisKeys.USER_SESSION_KEY, USER_SESSION_ID, userSession);

    HttpResponse<String> response =
        this.send(this.requestWithSession("/api/v1/items").GET().build());

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(DOWNSTREAM.getRequests()).isEmpty();
    assertThat(output).contains("Failed to read user session").doesNotContain(ACCESS_TOKEN);
  }

  @ParameterizedTest
  @ValueSource(strings = {"same-site", "cross-site"})
  @DisplayName("Изменяющий запрос с другого origin возвращает 403 и не проксируется")
  void api_crossOriginUnsafeRequest_returns403(String secFetchSite) throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response =
        this.send(
            this.requestWithSession("/api/v1/items")
                .header(SEC_FETCH_SITE, secFetchSite)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build());

    assertThat(response.statusCode()).isEqualTo(403);
    assertThat(errorCode(response)).isEqualTo(REQUEST_REJECTED_ERROR_CODE);
    assertThat(DOWNSTREAM.getRequests()).isEmpty();
  }

  @Test
  @DisplayName("Изменяющий запрос с другого origin без сессии возвращает 403, а не 401")
  void api_crossOriginUnsafeRequestWithoutSession_returns403() throws Exception {
    HttpResponse<String> response =
        this.send(
            this.request("/api/v1/items")
                .header(SEC_FETCH_SITE, "cross-site")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build());

    assertThat(response.statusCode()).isEqualTo(403);
    assertThat(errorCode(response)).isEqualTo(REQUEST_REJECTED_ERROR_CODE);
  }

  @Test
  @DisplayName("Изменяющий запрос с того же origin проксируется")
  void api_sameOriginUnsafeRequest_isProxied() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response =
        this.send(
            this.requestWithSession("/api/v1/items")
                .header(SEC_FETCH_SITE, "same-origin")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(DOWNSTREAM.getRequests()).hasSize(1);
  }

  @Test
  @DisplayName("Безопасный запрос с другого origin проксируется")
  void api_crossOriginSafeRequest_isProxied() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response =
        this.send(
            this.requestWithSession("/api/v1/items")
                .header(SEC_FETCH_SITE, "cross-site")
                .GET()
                .build());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(DOWNSTREAM.getRequests()).hasSize(1);
  }

  @Test
  @DisplayName("Запрос вне /api не проксируется")
  void nonApi_activeSession_isNotProxied() throws Exception {
    this.saveUserSession(Instant.now().plus(Duration.ofMinutes(5)));

    HttpResponse<String> response = this.send(this.requestWithSession("/other").GET().build());

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(DOWNSTREAM.getRequests()).isEmpty();
  }

  // endregion
  // region Private static

  private static String errorCode(HttpResponse<String> response) {
    return OBJECT_MAPPER.readTree(response.body()).path("errorCode").asString();
  }

  private static FakeDownstream createDownstream() {
    try {
      return new FakeDownstream();
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException("Failed to start fake downstream", e);
    }
  }

  // endregion
  // region Private

  /**
   * Сохраняет сессию в формате сервиса auth, включая поля, которые web-bff не читает.
   *
   * @param accessTokenExpiresDate Дата истечения срока действия access токена.
   */
  private void saveUserSession(Instant accessTokenExpiresDate) {
    Map<String, Object> userSession = new LinkedHashMap<>();
    userSession.put("oidcProviderSessionId", "provider_session_id");
    userSession.put("accessToken", ACCESS_TOKEN);
    userSession.put("accessTokenExpiresDate", accessTokenExpiresDate.toString());
    userSession.put("idToken", "id_token");
    userSession.put("idTokenExpiresDate", accessTokenExpiresDate.toString());
    userSession.put("nonce", "nonce");
    userSession.put("refreshToken", "refresh_token");
    userSession.put("createdDate", Instant.now().toString());
    this.redisClient.hset(
        RedisKeys.USER_SESSION_KEY, USER_SESSION_ID, OBJECT_MAPPER.writeValueAsString(userSession));
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + this.port + path));
  }

  private HttpRequest.Builder requestWithSession(String path) {
    return this.request(path).header("Cookie", CookieNames.USER_SESSION_ID + "=" + USER_SESSION_ID);
  }

  private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
    return this.httpClient.send(request, HttpResponse.BodyHandlers.ofString());
  }

  // endregion
}
