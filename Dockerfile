FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /app
COPY lib ./lib
COPY src ./src
RUN mkdir -p out && javac -encoding UTF-8 -cp "lib/*" -d out src/motorsense/*.java src/motorsense/ds/*.java src/motorsense/ui/*.java

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=builder /app/out ./out
COPY lib ./lib
COPY index.html ./index.html
COPY config.properties.example ./config.properties

EXPOSE 1099 8080
CMD ["sh", "-c", "java -cp out:lib/* motorsense.RmiServer & sleep 2 && exec java -cp out:lib/* motorsense.Gateway"]
