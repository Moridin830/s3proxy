# S3Proxy + OpenStack Swift в Docker Compose

Готовое решение для запуска S3Proxy (с патчем для больших объектов) как прокси к OpenStack Swift.

## Особенности

- ✅ **Патч SpoolInputStream** — поддержка объектов 500 MB – 4 GB без OOM
- ✅ **Docker Compose** — одна команда для запуска
- ✅ **Готовый JAR** — не требует сборки Maven
- ✅ **Встроенный Swift + Keystone** — для тестирования
- ✅ **Настроенные параметры** — heap JVM, spool threshold, max threads

## Быстрый старт

### 1. Склонировать репозиторий

```bash
git clone https://github.com/Moridin830/s3proxy.git
cd s3proxy/examples/docker-swift
```

### 2. Убедиться что JAR существует

JAR должен быть в `s3proxy.jar` (в этой же директории). Если его нет, скопируйте из `dist/`:

```bash
cp ../../dist/s3proxy.jar .
```

Или соберите проект (требуется Maven 3.7+ и Java 17+):

```bash
cd ../..
mvn clean package -DskipTests -Pjdeps
mkdir -p dist
cp target/s3proxy-*-jar-with-dependencies.jar dist/s3proxy.jar
cd examples/docker-swift
cp ../../dist/s3proxy.jar .
```

### 3. Собрать и запустить

```bash
docker-compose up -d --build
```

Первая сборка займёт 2-5 минут (скачивание образов + сборка s3proxy).

### 4. Проверить статус

```bash
docker-compose ps
docker-compose logs -f s3proxy
docker-compose logs -f swift-keystone
```

### 5. Настроить Swift endpoint (один раз)

После первого запуска нужно зарегистрировать Swift endpoint в Keystone:

```bash
# Узнать порт Swift API
docker ps | grep swift-keystone

# Зарегистрировать endpoint (замените PORT на актуальный)
docker exec swift-keystone /swift/bin/register-swift-endpoint.sh http://127.0.0.1:PORT/
```

### 6. Тестовый запрос

```bash
# Используйте AWS CLI
aws s3 mb s3://test-bucket --endpoint-url http://localhost:8080
aws s3 cp test-file.bin s3://test-bucket/ --endpoint-url http://localhost:8080
```

Или через `swift` CLI внутри контейнера:

```bash
docker exec -it swift-keystone swift -A http://127.0.0.1:5000/v3 -U test:demo -K demo stat
```

## Конфигурация

### Параметры в `docker-compose.yml`

| Переменная | Описание | Значение по умолчанию |
|------------|----------|----------------------|
| `S3PROXY_AUTHORIZATION` | Тип авторизации S3 API | `aws-v2-or-v4` |
| `S3PROXY_IDENTITY` | S3 identity (access key) | `local-identity` |
| `S3PROXY_CREDENTIAL` | S3 credential (secret key) | `local-credential` |
| `S3PROXY_JAVA_OPTS` | JVM options | `-Xms1g -Xmx3g` |
| `S3PROXY_V4_MAX_NON_CHUNKED_REQ_SIZE` | Макс. размер V4 запроса в памяти | `268435456` (256 MB) |
| `S3PROXY_V4_SPOOL_THRESHOLD` | Порог spool на диск | `33554432` (32 MB) |
| `S3PROXY_JETTY_MAX_THREADS` | Макс. потоков Jetty | `5` |
| `S3PROXY_JETTY_VIRTUAL_THREADS` | Виртуальные потоки | `true` |

### Подключение к вашему Swift

Отредактируйте `docker-compose.yml`, заменив `swift-keystone` на ваш Swift endpoint:

```yaml
environment:
  JCLOUDS_PROVIDER: openstack-swift
  JCLOUDS_ENDPOINT: https://your-swift-auth-url/v3
  JCLOUDS_IDENTITY: your-tenant:your-user
  JCLOUDS_CREDENTIAL: your-password
  OPENSTACK_SWIFT_SDK_PROJECT_NAME: your-project
```

## Проверка spool

Во время загрузки большого объекта (>32 MB) в `/tmp` появятся временные файлы:

```bash
# На хосте
watch -n 1 'ls -lh /tmp/s3proxy-spool-* 2>/dev/null || echo "Нет активных загрузок"'

# Внутри контейнера
docker exec s3proxy-swift ls -lh /tmp/s3proxy-spool-* 2>/dev/null
```

Файлы автоматически удаляются после завершения загрузки.

## Мониторинг

```bash
# Логи
docker-compose logs -f s3proxy

# Heap usage
docker exec s3proxy-swift jcmd 1 GC.heap_info

# Disk usage для spool
docker exec s3proxy-swift df -h /tmp
```

## Troubleshooting

### Проблема: JAR не найден

**Решение:**
```bash
# Скопируйте JAR из dist/
cp ../../dist/s3proxy.jar .

# Или соберите проект
cd ../..
mvn clean package -DskipTests -Pjdeps
mkdir -p dist
cp target/s3proxy-*-jar-with-dependencies.jar dist/s3proxy.jar
cd examples/docker-swift
cp ../../dist/s3proxy.jar .
```

### Проблема: OOM при загрузке

**Решение:**
1. Уменьшите `S3PROXY_JETTY_MAX_THREADS` до 3
2. Увеличьте `JAVA_OPTS` heap (если RAM позволяет)
3. Проверьте место в `/tmp` на хосте

### Проблема: Медленная загрузка

**Причина:** `/tmp` на медленном диске.

**Решение:**
```yaml
volumes:
  - /fast/disk/tmp:/tmp  # SSD раздел
```

### Проблема: Swift connection refused

**Причина:** Swift proxy не готов или неправильный endpoint.

**Решение:**
```bash
docker-compose logs swift-keystone
docker exec swift-keystone curl http://127.0.0.1:8080/auth/v1.0
```

### Проблема: Authentication failed

**Причина:** Swift endpoint не зарегистрирован в Keystone.

**Решение:**
```bash
# Зарегистрировать endpoint
docker exec swift-keystone /swift/bin/register-swift-endpoint.sh http://127.0.0.1:PORT/

# Проверить статус
docker exec swift-keystone openstack endpoint list
```

## Остановка

```bash
docker-compose down

# Удалить volumes (данные Swift)
docker-compose down -v
```

## Для продакшена

1. **Замените встроенный Swift** на ваш реальный Swift endpoint
2. **Используйте secrets** для credentials:
   ```yaml
   environment:
     JCLOUDS_CREDENTIAL_FILE: /run/secrets/swift_password
   secrets:
     - swift_password
   ```
3. **Настройте reverse proxy** (nginx) перед s3proxy для TLS
4. **Мониторинг:** Prometheus metrics на порту 9090
5. **Логирование:** Настройте log aggregation

## Доступные credentials

Встроенный Swift + Keystone создаёт следующие учётные записи:

| Пользователь | Пароль | Проект | Права |
|--------------|--------|--------|-------|
| admin | 7a04a385b907caca141f | admin | admin |
| demo | demo | test | user |
| swift | fingertips | service | admin (service) |

## Структура проекта

```
s3proxy/
├── dist/
│   └── s3proxy.jar          # Готовый JAR (56 MB)
├── examples/docker-swift/
│   ├── s3proxy.jar          # Копия JAR для Docker build
│   ├── Dockerfile           # Dockerfile для s3proxy
│   ├── docker-compose.yml   # Docker Compose конфигурация
│   ├── .env                 # Переменные окружения
│   ├── .dockerignore        # Docker ignore
│   └── README.md            # Эта инструкция
└── src/                     # Исходный код
```

## Лицензия

Apache License 2.0
