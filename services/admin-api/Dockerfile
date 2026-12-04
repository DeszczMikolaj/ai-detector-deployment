# Obraz admin-api (ADR-0011, ADR-0024). Build z katalogu services/admin-api:
#   docker build -t admin-api .
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# Maven w wersji przypiętej przez wrapper (.mvn/wrapper/maven-wrapper.properties), tak jak lokalnie i w CI.
COPY mvnw pom.xml ./
COPY .mvn ./.mvn
RUN ./mvnw -B -ntp dependency:go-offline
COPY src ./src
RUN ./mvnw -B -ntp -DskipTests package \
 && java -Djarmode=tools -jar target/admin-api-*.jar extract --layers --launcher --destination /app

FROM eclipse-temurin:21-jre
# Bez roota w kontenerze.
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
# Warstwy od najrzadziej zmienianych: zależności → loader → snapshoty → kod aplikacji (szybszy push do ECR).
COPY --from=build /app/dependencies/ ./
COPY --from=build /app/spring-boot-loader/ ./
COPY --from=build /app/snapshot-dependencies/ ./
COPY --from=build /app/application/ ./
USER app
EXPOSE 8080
# Pamięć JVM względem limitu kontenera: t3.medium (4 GB) dzieli z PostgreSQL i Caddy (ADR-0024).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
