# ---- Build Stage ----
FROM maven:3.9.6-eclipse-temurin-21 AS builder
WORKDIR /app

# Copy pom.xml first to cache dependency downloads as a separate layer.
# This avoids re-downloading the internet on every source code change.
COPY pom.xml .
RUN mvn dependency:go-offline -q

COPY src ./src
RUN mvn clean package -DskipTests -q

# ---- Runtime Stage ----
# Use a minimal JRE image — we don't need the full JDK at runtime.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Create a non-root user for security best practice
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser

COPY --from=builder /app/target/log-summarizer-1.0.0.jar app.jar

# Expose the application port
EXPOSE 8081

# JVM tuning for containers:
#   -XX:+UseContainerSupport        → respect cgroup memory limits
#   -XX:MaxRAMPercentage=75.0       → use up to 75% of container memory for heap
#   -Djava.security.egd=...         → faster SecureRandom startup on Linux
ENTRYPOINT ["java", \
            "-XX:+UseContainerSupport", \
            "-XX:MaxRAMPercentage=75.0", \
            "-Djava.security.egd=file:/dev/./urandom", \
            "-jar", "app.jar"]
