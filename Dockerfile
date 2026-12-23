FROM node:22.24.0-alpine AS client
WORKDIR /client
COPY client/package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY client/ ./
RUN npm run build

FROM eclipse-temurin:21.0.13.1_2-jdk-noble AS server
# Without unzip the wrapper switches to tar.gz, which has a different checksum.
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
WORKDIR /server
COPY server/.mvn/ .mvn/
COPY server/mvnw server/pom.xml ./
COPY server/src/main/ src/main/
COPY --from=client /client/dist/ src/main/resources/static/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:21.0.13.1_2-jre-alpine
WORKDIR /app
COPY --from=server /server/target/krikbuzz.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
