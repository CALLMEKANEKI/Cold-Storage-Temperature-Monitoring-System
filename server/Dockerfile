# Build context là thư mục gốc repo (xem deploy/docker-compose.yml, profile "full").
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY . .
RUN mvn -B -ntp -q -pl server -am -DskipTests package \
 && mvn -B -ntp -q -pl server dependency:copy-dependencies -DoutputDirectory=target/lib -DincludeScope=runtime

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /src/server/target/lib /app/lib
COPY --from=build /src/server/target/server-*.jar /app/server.jar
ENV TZ=UTC
EXPOSE 9000 8080
ENTRYPOINT ["java", "-Duser.timezone=UTC", "-cp", "/app/server.jar:/app/lib/*", "com.coldstorage.server.ServerApplication"]
