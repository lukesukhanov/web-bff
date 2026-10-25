package ru.lukesv.webbff.app.models.redis;

import jakarta.annotation.Nonnull;
import java.time.Instant;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Сессия пользователя. */
@RequiredArgsConstructor
@Getter
public final class UserSession {
  // region Fields

  /** Access токен, выданный агенту пользователя. */
  @Nonnull private final String accessToken;

  /** Дата истечения срока действия access токена. */
  @Nonnull private final Instant accessTokenExpiresDate;

  /** Refresh токен, выданный агенту пользователя. */
  @Nonnull private final String refreshToken;

  /** ID токен, выданный агенту пользователя. */
  @Nonnull private final String idToken;

  /** Дата истечения срока действия ID токена. */
  @Nonnull private final Instant idTokenExpiresDate;

  // endregion
}
