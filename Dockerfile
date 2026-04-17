# 1단계: 빌드 환경
FROM eclipse-temurin:17-jdk-alpine AS builder
WORKDIR /app
COPY . .
RUN chmod +x ./gradlew
RUN ./gradlew bootJar -x test

# 2단계: 실행 환경
FROM eclipse-temurin:17-jdk-alpine
WORKDIR /app
COPY --from=builder /app/build/libs/*.jar app.jar
# 🚨 추가: jar 파일 옆에 blacklist.txt 도 같이 챙겨오기!
COPY blacklist.txt /app/blacklist.txt
COPY bj.txt /app/bj.txt

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]