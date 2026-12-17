# 1. 빌드 단계
FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /app

RUN echo "rootProject.name = 'backend'" > settings.gradle

# 의존성은 build.gradle 이 바뀔 때만 다시 받도록 소스보다 먼저 내려받아 별도 레이어로 둔다.
COPY gradlew build.gradle gradle.properties ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew downloadDependencies --no-daemon

# 테스트 코드만 바뀌었을 때 이미지를 다시 빌드하지 않도록 src/main 만 넣는다.
COPY src/main ./src/main
RUN ./gradlew bootJar --no-daemon

# 실행 JAR 을 app.jar(우리 코드)와 lib/(의존성)로 나눈다. 코드만 바뀌면 lib 레이어는 다시 만들지 않는다.
RUN java -Djarmode=tools -jar build/libs/app.jar extract --destination extracted

# 2. 실행 단계 (컴파일러가 필요 없으므로 JRE 를 쓴다)
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

COPY --from=build /app/extracted/lib ./lib
COPY --from=build /app/extracted/app.jar ./app.jar

# 앱이 뚫려도 컨테이너 안에서 root 권한을 얻지 못하게 한다.
RUN useradd --system --no-create-home --shell /usr/sbin/nologin ezpay
USER ezpay

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
