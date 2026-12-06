FROM maven:3.10.2-eclipse-temurin-21-noble AS build
WORKDIR /app

COPY pom.xml .
COPY src src

RUN mvn -B -DskipTests package \
  org.apache.maven.plugins:maven-dependency-plugin:3.11.0:copy-dependencies \
  -DincludeScope=runtime

FROM eclipse-temurin:21.0.13.1_2-jre-noble
WORKDIR /app

COPY --from=build /app/target/gitActionHW-1.0-SNAPSHOT.jar app.jar
COPY --from=build /app/target/dependency/ lib/

ENTRYPOINT ["java", "-cp", "app.jar:lib/*", "org.example.finance.cli.Main"]