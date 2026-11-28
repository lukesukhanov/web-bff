# web-bff

API-шлюз GradeUp: принимает `/api/vN/**`, проверяет сессию в общем Redis и проксирует запросы в
`gradeup-learning`. Порт — `30101`. Наружу доступен только через nginx.

## Стек

- Java 25, Spring Boot 4.1.1, Gradle 9.8.1
- Spring Cloud Gateway Server MVC (servlet, не WebFlux)
- Jedis + Redis
- Error Prone + NullAway, Spotless

## Маршрутизация

```text
браузер -> nginx -> web-bff (:30101) -> gradeup-learning (:30001)
```

`configs/RouterConfig` — единственный маршрут: `/api/**` проксируется на URL из
`ru.lukesv.routes.forward-urls.api`. Path и query сохраняются, меняются только scheme/host/port.

Порядок фильтров:

1. `CrossOriginRequestFilter` — отклоняет изменяющие cross-origin запросы по `Sec-Fetch-Site`.
2. `AuthorizeFilter` — читает cookie `userSessionId`, достаёт сессию из Redis и подставляет
   `Authorization: Bearer <accessToken>`, удаляя все cookie.
3. `DownstreamErrorFilter` — превращает ошибки обращения к downstream в `502`/`504`.

Контроллеров в BFF нет: новые API добавляются в `gradeup-learning`, а не сюда.

## Ошибки

| Ситуация | Ответ |
|---|---|
| Нет cookie, нет сессии, истёк access token или JSON не читается | `401` без тела |
| Изменяющий cross-origin запрос | `403`, `001.0013` |
| Redis недоступен | `503`, `001.0012` |
| Таймаут downstream | `504`, `001.0012` |
| Другая ошибка соединения с downstream | `502`, `001.0012` |

Таймауты HTTP-клиента: connect `2s`, read `5s`. Долгий downstream вернёт `504` раньше, чем
nginx (там `300s`).

## Конфигурация

| Переменная | Назначение |
|---|---|
| `API_URL` | Абсолютный URL `gradeup-learning` без path/query, например `http://127.0.0.1:30001`. |
| `TRUSTED_PROXIES` | Regex IP-адресов доверенных прокси для обработки `X-Forwarded-*`. |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_DB_INDEX`, `REDIS_LOGIN`, `REDIS_PASSWORD` | Подключение к Redis. |
| `SERVER_PORT` | Порт сервиса; в dev/prod задаётся как `30101`. |

Свойства валидируются при старте: без обязательных значений сервис не поднимется.

## Локальный запуск

Сначала опубликуйте общие артефакты:

```bash
(cd ../shared && ./gradlew publishToMavenLocal)
(cd ../auth && ./gradlew :shared:publishToMavenLocal)
```

Затем создайте локальный конфиг:

```bash
cp app/src/main/resources/application-dev.yaml.sample app/src/main/resources/application-dev.yaml
```

В sample у `api` указан `https`, но локальный `gradeup-learning` слушает HTTP — поставьте
`api: http://127.0.0.1:30001`.

```bash
SPRING_PROFILES_ACTIVE=dev ./gradlew :app:bootRun
```

Без `logback-properties.xml` root level = `WARN`; для `INFO` скопируйте sample.

## Redis-контракт

BFF-модель `UserSession` содержит только `accessToken` и `accessTokenExpiresDate`. Остальные
поля auth игнорируются. Переименование или удаление этих полей в `auth` ломает BFF — менять
нужно синхронно оба репозитория.

BFF не обновляет токены и не валидирует JWT: он только читает сессию из Redis. Обновление —
задача `auth`; UI на `401` вызывает `/api/v1/oidc/session` и повторяет запрос один раз.

## Сборка и проверка

```bash
./gradlew build
./gradlew spotlessApply
```

Тестовых исходников и CI в репозитории нет; проверка — сборка и ручной сценарий через nginx.

## Связанные репозитории

- [`shared`](../shared/README.md)
- [`auth`](../auth/README.md)
- [`gradeup-learning`](../gradeup-learning/README.md)
- [`gradeup-ui`](../gradeup-ui/README.md)
- [`gradeup-devops`](../gradeup-devops/README.md)
