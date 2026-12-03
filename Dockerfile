FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace/Backend

COPY Backend/pom.xml ./pom.xml
COPY Backend/src ./src

RUN mvn -B -ntp clean package dependency:copy-dependencies

FROM eclipse-temurin:17-jre
WORKDIR /app

COPY --from=build /workspace/Backend/target/classes ./Backend/target/classes
COPY --from=build /workspace/Backend/target/dependency ./Backend/target/dependency
COPY Frontend ./Frontend

RUN groupadd --system app \
    && useradd --system --gid app --home-dir /app --no-create-home app \
    && chown -R app:app /app

WORKDIR /app/Backend
ENV PORT=8080
ENV FRONTEND_DIR=/app/Frontend
EXPOSE 8080

USER app
ENTRYPOINT ["java", "-Duser.timezone=UTC", "-cp", "target/classes:target/dependency/*", "com.fooddonation.Main"]
