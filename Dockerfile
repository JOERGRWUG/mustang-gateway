# Stage 1: Spring-Boot-Gateway bauen
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# Stage 2: Laufzeit mit Mustang-CLI
FROM eclipse-temurin:17-jre
ARG MUSTANG_VERSION=2.27.0
RUN useradd -r -u 10001 app && mkdir -p /opt/mustang && chown app /opt/mustang
ADD --chown=app https://www.mustangproject.org/deploy/Mustang-CLI-${MUSTANG_VERSION}.jar /opt/mustang/Mustang-CLI.jar
COPY --from=build /src/target/mustang-gateway-1.0.0.jar /opt/app.jar
USER app
WORKDIR /tmp
# Mustang-CLI schreibt Logs in ./logs relativ zum Arbeitsverzeichnis (pro Aufruf Temp-Verzeichnis)
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s CMD wget -qO- http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java","-jar","/opt/app.jar"]
