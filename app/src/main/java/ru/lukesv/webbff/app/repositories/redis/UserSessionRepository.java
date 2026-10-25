package ru.lukesv.webbff.app.repositories.redis;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import redis.clients.jedis.RedisClient;
import ru.lukesv.auth.shared.constants.RedisKeys;
import ru.lukesv.webbff.app.models.redis.UserSession;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Репозиторий для работы с сессиями пользователей. */
@Repository
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class UserSessionRepository {
  // region Constants

  /** Маппер, не допускающий отсутствующих и null полей сессии. */
  private static final ObjectMapper OBJECT_MAPPER =
      JsonMapper.builder()
          .enable(
              DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
              DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES)
          .build();

  // endregion
  // region Dependencies

  private final RedisClient redisClient;

  // endregion
  // region Public

  /**
   * Получает сессию пользователя.
   *
   * <p>Сессия, которую не удалось прочитать (например, сохранённая в несовместимом формате или без
   * обязательного поля), считается отсутствующей.
   *
   * @param userSessionId ID сессии пользователя.
   * @return Сессия пользователя.
   */
  public Optional<UserSession> get(String userSessionId) {
    String userSessionAsString = this.redisClient.hget(RedisKeys.USER_SESSION_KEY, userSessionId);

    if (userSessionAsString == null) {
      return Optional.empty();
    }

    try {
      return Optional.of(OBJECT_MAPPER.readValue(userSessionAsString, UserSession.class));
    } catch (JacksonException e) {
      LOGGER.error(
          "Failed to read user session, treating it as missing: {}", e.getClass().getName());
      return Optional.empty();
    }
  }

  // endregion
}
