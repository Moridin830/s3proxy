# S3Proxy + OpenStack Swift в Docker Compose

Готовое решение для запуска S3Proxy (с патчем для больших объектов) как прокси к OpenStack Swift.

## Особенности

- ✅ **Патч SpoolInputStream** — поддержка объектов 500 MB – 4 GB без OOM
- ✅ **Docker Compose** — одна команда для запуска
- ✅ **Встроенный Swift** — для тестирования (замените на ваш Swift в продакшене)
- ✅ **Настроенные параметры** — heap JVM, spool threshold, max threads

## Быстрый старт

### 1. Склонировать репозиторий

```bash
git clone https://github.com/Moridin830/s3proxy.git
cd s3proxy/examples/docker-swift
```

### 2. Собрать и запустить

```bash
docker-compose up -d --build
```

Первая сборка займёт 5-10 минут (компиляция Java + сборка Docker image).

### 3. Проверить статус

```bash
docker-compose ps
docker-compose logs -f s3proxy
```

### 4. Тестовый запрос

```bash
# Создать тестовый bucket
curl -X PUT http://localhost:8080/test-bucket \
  -H "Authorization: AWS4-HMAC-SHA256 Credential=local-identity/20231221/us-east-1/s3/aws4_request" \
  -H "x-amz-date: 20231221T120000Z" \
  -H "x-amz-content-sha256: e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855" \
  -H "x-amz-signature: ..."

# Или используйте AWS CLI:
aws s3 mb s3://test-bucket --endpoint-url http://localhost:8080
aws s3 cp test-file.bin s3://test-bucket/ --endpoint-url http://localhost:8080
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

Отредактируйте `docker-compose.yml`, заменив `swift-proxy` на ваш Swift endpoint:

```yaml
environment:
  JCLOUDS_PROVIDER: openstack-swift
  JCLOUDS_ENDPOINT: https://your-swift-auth-url/v3
  JCLOUDS_IDENTITY: your-tenant:your-user
  JCLOUDS_CREDENTIAL: your-password
  OPENSTACK_SWIFT_SDK_PROJECT_NAME: your-project
```

Или используйте `.env` файл для secrets.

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
docker-compose logs swift-proxy
curl http://localhost:8081/auth/v1.0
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

## Лицензия

Apache License 2.0
