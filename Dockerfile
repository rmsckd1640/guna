# 실제 서비스용 이미지 (설계서 11). 테스트는 CI가 돌리므로 여기서는 jar만 만든다.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon bootJar && cp "$(ls build/libs/*.jar | grep -v -- -plain)" app.jar

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --uid 10001 guna
COPY --from=build /app/app.jar app.jar
USER guna
EXPOSE 8080
# exec 형식이라 호스팅이 보낸 SIGTERM을 자바가 바로 받는다 (설계서 5.4).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
