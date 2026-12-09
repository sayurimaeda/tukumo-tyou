FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY mvnw ./
COPY .mvn ./.mvn
COPY src/main ./src/main
RUN sh ./mvnw -B -Dmaven.test.skip=true package \
    && cp target/tukumo-tyou-*.jar /build/application.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/application.jar ./application.jar
USER 10001:10001
ENV SPRING_PROFILES_ACTIVE=portfolio
EXPOSE 10000
ENTRYPOINT ["java", "-jar", "/app/application.jar"]
