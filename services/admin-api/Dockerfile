# Obraz admin-api (ADR-0011, ADR-0024). Kontekst = katalog główny repo (P05: CSS panelu z packages/design-system):
#   docker build -f services/admin-api/Dockerfile -t admin-api .
# Pliki wpuszczane do kontekstu: services/admin-api/Dockerfile.dockerignore.

# CSS panelu bez Node.js: Tailwind standalone CLI pobrany i sprawdzony SHA-256 przez skrypt systemu projektowego
# (packages/design-system/scripts/tailwind.sh), klasy narzędziowe zbierane z szablonów JTE (@source w admin.css).
FROM eclipse-temurin:21-jdk AS css
WORKDIR /w
COPY packages/design-system/scripts/tailwind.sh packages/design-system/scripts/tailwind.sha256 packages/design-system/scripts/
RUN bash packages/design-system/scripts/tailwind.sh > /tmp/tailwind-path
COPY packages/design-system/src packages/design-system/src
COPY services/admin-api/src/main/jte services/admin-api/src/main/jte
# Budżet CSS ≤ 25 KB gzip na panel (megaprompt sekcja 5) — przekroczenie przerywa build obrazu.
RUN "$(cat /tmp/tailwind-path)" --input packages/design-system/src/admin.css --output /w/admin.css --minify \
 && size="$(gzip -9c /w/admin.css | wc -c)" \
 && echo "admin.css: ${size} B gzip" \
 && test "${size}" -le 25600

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# Maven w wersji przypiętej przez wrapper (.mvn/wrapper/maven-wrapper.properties), tak jak lokalnie i w CI.
COPY services/admin-api/mvnw services/admin-api/pom.xml ./
COPY services/admin-api/.mvn ./.mvn
RUN ./mvnw -B -ntp dependency:go-offline
COPY services/admin-api/src ./src
COPY --from=css /w/admin.css ./src/main/resources/static/assets/admin.css
# Fonty z własnego hosta (admin.css odwołuje się do ./fonts/*.woff2) razem z licencją OFL.
COPY packages/design-system/fonts/*.woff2 packages/design-system/fonts/OFL.txt ./src/main/resources/static/assets/fonts/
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
