package ru.lukesv.webbff.app.configs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import ru.lukesv.auth.shared.constants.CookieNames;
import tools.jackson.databind.ObjectMapper;

/** Тесты маршрута API при недоступном redis: на его порту никто не слушает. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RouterConfigRedisUnavailableTest {
  // region Constants

  private static final FakeDownstream DOWNSTREAM = createDownstream();

  // endregion
  // region Fields

  private final HttpClient httpClient =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  @LocalServerPort private int port;

  // endregion
  // region Configuration

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    DOWNSTREAM.registerRouteProperties(registry);
    registry.add("ru.lukesv.redis.host", () -> InetAddress.getLoopbackAddress().getHostAddress());
    registry.add("ru.lukesv.redis.port", RouterConfigRedisUnavailableTest::freePort);
    registry.add("ru.lukesv.redis.database", () -> 0);
    registry.add("ru.lukesv.redis.user", () -> "test");
    registry.add("ru.lukesv.redis.password", () -> "test_password");
    registry.add("spring.cloud.gateway.server.webmvc.trusted-proxies", () -> "10\\.0\\.0\\.1");
  }

  @AfterAll
  static void stopDownstream() {
    DOWNSTREAM.close();
  }

  // endregion
  // region Tests

  @Test
  @DisplayName(
      "Запрос с кукой сессии при недоступном redis возвращает 503 с кодом недоступности и не"
          + " проксируется")
  void api_redisUnavailable_returns503() throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + this.port + "/api/v1/items"))
            .header("Cookie", CookieNames.USER_SESSION_ID + "=user_session_id")
            .GET()
            .build();

    HttpResponse<String> response =
        this.httpClient.send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(new ObjectMapper().readTree(response.body()).path("errorCode").asString())
        .isEqualTo("001.0012");
    assertThat(DOWNSTREAM.getRequests()).isEmpty();
  }

  // endregion
  // region Private static

  private static FakeDownstream createDownstream() {
    try {
      return new FakeDownstream();
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException("Failed to start fake downstream", e);
    }
  }

  /** Порт, который был свободен в момент вызова: соединение с ним будет отклонено. */
  private static int freePort() {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      return socket.getLocalPort();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  // endregion
}
