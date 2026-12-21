# S3Proxy Dockerfile (без сборки Maven)
# Использует готовый JAR из s3proxy.jar

FROM docker.io/library/eclipse-temurin:17-jre-alpine

LABEL maintainer="Moridin830"
LABEL description="S3Proxy with V4 spool patch for large object uploads"

WORKDIR /opt/s3proxy

# Установка зависимостей
RUN apk add --no-cache bash curl

# Копирование JAR
COPY s3proxy.jar /opt/s3proxy/s3proxy.jar

# Создание скрипта запуска
COPY <<'SCRIPT' /opt/s3proxy/run.sh
#!/bin/bash

# Чтение конфигурации из переменных окружения
PROPERTIES_FILE=/tmp/s3proxy.properties

# Функция для получения значения с default
get_env() {
    local var_name="$1"
    local default_value="$2"
    local value="${!var_name}"
    echo "${value:-$default_value}"
}

# Генерация properties файла
cat > $PROPERTIES_FILE << PROPS
s3proxy.endpoint=$(get_env S3PROXY_ENDPOINT "http://0.0.0.0:80")
s3proxy.authorization=$(get_env S3PROXY_AUTHORIZATION "aws-v2-or-v4")
s3proxy.identity=$(get_env S3PROXY_IDENTITY "local-identity")
s3proxy.credential=$(get_env S3PROXY_CREDENTIAL "local-credential")
s3proxy.keystore-path=$(get_env S3PROXY_KEYSTORE_PATH "keystore.jks")
s3proxy.keystore-password=$(get_env S3PROXY_KEYSTORE_PASSWORD "password")
s3proxy.v4-spool-threshold=$(get_env S3PROXY_V4_SPOOL_THRESHOLD "33554432")
s3proxy.v4-max-non-chunked-request-size=$(get_env S3PROXY_V4_MAX_NON_CHUNKED_REQ_SIZE "268435456")
s3proxy.jetty.max-threads=$(get_env S3PROXY_JETTY_MAX_THREADS "5")
s3proxy.jetty.virtual-threads=$(get_env S3PROXY_JETTY_VIRTUAL_THREADS "true")
jclouds.provider=$(get_env JCLOUDS_PROVIDER "filesystem")
jclouds.endpoint=$(get_env JCLOUDS_ENDPOINT "")
jclouds.identity=$(get_env JCLOUDS_IDENTITY "remote-identity")
jclouds.credential=$(get_env JCLOUDS_CREDENTIAL "remote-credential")
jclouds.filesystem.basedir=$(get_env JCLOUDS_FILESYSTEM_BASEDIR "/data")
PROPS

# Добавление Swift-specific settings если нужно
if [ -n "$OPENSTACK_SWIFT_SDK_PROJECT_NAME" ]; then
    echo "openstack-swift-sdk.project-name=$OPENSTACK_SWIFT_SDK_PROJECT_NAME" >> $PROPERTIES_FILE
    echo "openstack-swift-sdk.user-domain-name=${OPENSTACK_SWIFT_SDK_USER_DOMAIN_NAME:-Default}" >> $PROPERTIES_FILE
    echo "openstack-swift-sdk.project-domain-name=${OPENSTACK_SWIFT_SDK_PROJECT_DOMAIN_NAME:-Default}" >> $PROPERTIES_FILE
fi

# JVM options
JAVA_OPTS="${S3PROXY_JAVA_OPTS:--Xms1g -Xmx3g}"

# Запуск
exec java $JAVA_OPTS -DLOG_LEVEL=${LOG_LEVEL:-info} -jar /opt/s3proxy/s3proxy.jar --properties $PROPERTIES_FILE
SCRIPT

RUN chmod +x /opt/s3proxy/run.sh

# Создание директории для данных
RUN mkdir -p /data /tmp

EXPOSE 80 443

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s \
    CMD curl -f http://localhost:80/healthz || exit 1

ENTRYPOINT ["/opt/s3proxy/run.sh"]
