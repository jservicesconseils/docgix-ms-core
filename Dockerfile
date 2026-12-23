FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
# pom.xml seul d'abord : les dépendances restent en cache tant qu'il ne change pas.
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# Lit le texte des courriers numérisés (TextReader).
RUN apk add --no-cache tesseract-ocr tesseract-ocr-data-fra tesseract-ocr-data-eng
RUN adduser -D -H docgix
USER docgix
COPY --from=build /build/target/*.jar app.jar
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "app.jar"]
