package ru.lukesv.webbff.app.configs;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Фейковый нижестоящий сервис для тестов.
 *
 * <p>Поднимает HTTPS сервер на случайном loopback порту с самоподписанным сертификатом из {@link
 * #KEYSTORE_RESOURCE} (CN=localhost, SAN 127.0.0.1 и localhost), записывает каждый полученный
 * запрос и отвечает на него статусом {@link #setResponseStatus(int)} с телом {@link
 * #RESPONSE_BODY}. Сертификату доверяет только хранилище {@link #TRUSTSTORE_LOCATION}. Ответ можно
 * задержать ({@link #setResponseDelay(Duration)}) или вместо него оборвать соединение ({@link
 * #setDropConnection(boolean)}). Поведение сбрасывается методом {@link #reset()}.
 */
final class FakeDownstream implements AutoCloseable {
  // region Constants

  static final String RESPONSE_BODY = "{\"source\":\"downstream\"}";

  static final String RESPONSE_HEADER_NAME = "X-Downstream";

  static final String RESPONSE_HEADER_VALUE = "downstream_header_value";

  /** Хранилище доверенных сертификатов с сертификатом сервиса, в формате Spring ресурса. */
  private static final String TRUSTSTORE_LOCATION = "classpath:ssl/downstream-truststore.p12";

  /** Пароль хранилищ ключей и доверенных сертификатов. */
  private static final String STORE_PASSWORD = "test_password";

  private static final String KEYSTORE_RESOURCE = "/ssl/downstream-keystore.p12";

  // endregion
  // region Fields

  private final HttpsServer server;

  private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

  private volatile int responseStatus = 200;

  private volatile Duration responseDelay = Duration.ZERO;

  private volatile boolean dropConnection;

  // endregion
  // region Constructors

  FakeDownstream() throws IOException, GeneralSecurityException {
    this.server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    this.server.setHttpsConfigurator(new HttpsConfigurator(createSslContext()));
    this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    this.server.createContext("/", this::handle);
    this.server.start();
  }

  // endregion
  // region Methods

  /** Базовый URL сервиса. */
  String getBaseUrl() {
    InetSocketAddress address = this.server.getAddress();
    return "https://%s:%d".formatted(address.getHostString(), address.getPort());
  }

  /**
   * Направляет маршрут API в этот сервис и настраивает HTTP клиент шлюза доверять его сертификату.
   *
   * @param registry Реестр свойств теста.
   */
  void registerRouteProperties(DynamicPropertyRegistry registry) {
    registry.add("ru.lukesv.routes.forward-urls.api", this::getBaseUrl);
    registry.add("spring.ssl.bundle.jks.downstream.truststore.location", () -> TRUSTSTORE_LOCATION);
    registry.add("spring.ssl.bundle.jks.downstream.truststore.password", () -> STORE_PASSWORD);
    registry.add("spring.ssl.bundle.jks.downstream.truststore.type", () -> "PKCS12");
    registry.add("spring.http.clients.ssl.bundle", () -> "downstream");
  }

  /** Полученные запросы в порядке поступления. */
  List<RecordedRequest> getRequests() {
    return List.copyOf(this.requests);
  }

  void setResponseStatus(int responseStatus) {
    this.responseStatus = responseStatus;
  }

  void setResponseDelay(Duration responseDelay) {
    this.responseDelay = responseDelay;
  }

  /** Обрывать ли соединение вместо ответа (запрос при этом записывается). */
  void setDropConnection(boolean dropConnection) {
    this.dropConnection = dropConnection;
  }

  /** Забывает полученные запросы и возвращает поведение по умолчанию. */
  void reset() {
    this.requests.clear();
    this.responseStatus = 200;
    this.responseDelay = Duration.ZERO;
    this.dropConnection = false;
  }

  @Override
  public void close() {
    this.server.stop(0);
  }

  // endregion
  // region Handlers

  private void handle(HttpExchange exchange) throws IOException {
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    this.requests.add(
        new RecordedRequest(
            exchange.getRequestMethod(),
            exchange.getRequestURI().toString(),
            Map.copyOf(exchange.getRequestHeaders()),
            body));

    if (this.dropConnection) {
      // HttpServer закрывает соединение, если обработчик бросил исключение, не отправив ответ
      throw new IOException("Connection dropped by fake downstream");
    }

    sleep(this.responseDelay);
    byte[] bytes = RESPONSE_BODY.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.getResponseHeaders().set(RESPONSE_HEADER_NAME, RESPONSE_HEADER_VALUE);
    exchange.sendResponseHeaders(this.responseStatus, bytes.length);

    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  // endregion
  // region Private static

  private static SSLContext createSslContext() throws IOException, GeneralSecurityException {
    KeyStore keyStore = KeyStore.getInstance("PKCS12");

    try (InputStream in = FakeDownstream.class.getResourceAsStream(KEYSTORE_RESOURCE)) {
      if (in == null) {
        throw new IOException("Keystore not found: " + KEYSTORE_RESOURCE);
      }

      keyStore.load(in, STORE_PASSWORD.toCharArray());
    }

    KeyManagerFactory keyManagerFactory =
        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    keyManagerFactory.init(keyStore, STORE_PASSWORD.toCharArray());
    SSLContext sslContext = SSLContext.getInstance("TLS");
    sslContext.init(keyManagerFactory.getKeyManagers(), null, null);
    return sslContext;
  }

  private static void sleep(Duration duration) {
    if (duration.isZero()) {
      return;
    }

    try {
      Thread.sleep(duration);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  // endregion
  // region Records

  /**
   * Полученный запрос.
   *
   * @param method HTTP метод.
   * @param uri Путь с query строкой.
   * @param headers Хедеры; имена приведены к виду {@code Xxx-yyy}, поэтому читать их нужно через
   *     {@link #headerValues(String)} и {@link #header(String)}.
   * @param body Тело.
   */
  record RecordedRequest(
      String method, String uri, Map<String, List<String>> headers, String body) {
    /** Все значения хедера без учёта регистра имени. */
    List<String> headerValues(String name) {
      return this.headers.entrySet().stream()
          .filter((Map.Entry<String, List<String>> entry) -> entry.getKey().equalsIgnoreCase(name))
          .flatMap((Map.Entry<String, List<String>> entry) -> entry.getValue().stream())
          .toList();
    }

    /** Первое значение хедера без учёта регистра имени. */
    @Nullable String header(String name) {
      List<String> values = this.headerValues(name);
      return values.isEmpty() ? null : values.getFirst();
    }
  }

  // endregion
}
