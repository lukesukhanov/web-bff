package ru.lukesv.webbff.app.configs;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;

/**
 * Фейковый нижестоящий сервис для тестов.
 *
 * <p>Поднимает HTTP сервер на случайном loopback порту, записывает каждый полученный запрос и
 * отвечает на него статусом {@link #setResponseStatus(int)} с телом {@link #RESPONSE_BODY}.
 * Поведение сбрасывается методом {@link #reset()}.
 */
final class FakeDownstream implements AutoCloseable {
  // region Constants

  static final String RESPONSE_BODY = "{\"source\":\"downstream\"}";

  static final String RESPONSE_HEADER_NAME = "X-Downstream";

  static final String RESPONSE_HEADER_VALUE = "downstream_header_value";

  // endregion
  // region Fields

  private final HttpServer server;

  private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

  private volatile int responseStatus = 200;

  // endregion
  // region Constructors

  FakeDownstream() throws IOException {
    this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    this.server.createContext("/", this::handle);
    this.server.start();
  }

  // endregion
  // region Methods

  /** Базовый URL сервиса. */
  String getBaseUrl() {
    InetSocketAddress address = this.server.getAddress();
    return "http://%s:%d".formatted(address.getHostString(), address.getPort());
  }

  /** Полученные запросы в порядке поступления. */
  List<RecordedRequest> getRequests() {
    return List.copyOf(this.requests);
  }

  void setResponseStatus(int responseStatus) {
    this.responseStatus = responseStatus;
  }

  /** Забывает полученные запросы и возвращает поведение по умолчанию. */
  void reset() {
    this.requests.clear();
    this.responseStatus = 200;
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
    byte[] bytes = RESPONSE_BODY.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.getResponseHeaders().set(RESPONSE_HEADER_NAME, RESPONSE_HEADER_VALUE);
    exchange.sendResponseHeaders(this.responseStatus, bytes.length);

    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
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
