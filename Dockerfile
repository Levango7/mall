# syntax=docker/dockerfile:1

# 构建阶段：与运行阶段保持 Java 25（LTS），产物为可执行 fat jar
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
# 国内网络使用阿里云镜像；海外构建可替换 deploy/maven/settings.xml
COPY deploy/maven/settings.xml /root/.m2/settings.xml
COPY pom.xml .
RUN mvn -B -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:25-jre-alpine
RUN apk add --no-cache tzdata \
    && addgroup -S app \
    && adduser -S -G app app
WORKDIR /app
COPY --from=build /build/target/e-commerce-1.0-SNAPSHOT.jar /app/app.jar

ENV TZ=Asia/Shanghai \
    SERVER_PORT=8080 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -Duser.timezone=Asia/Shanghai"

USER app
EXPOSE 8080

# 只读探活：健康检查不泄露配置与指标
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -q -O - "http://127.0.0.1:${SERVER_PORT}/ecommerce/actuator/health" \
        | grep -q '"status":"UP"' || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
