# 실행·배포·테스트

## 로컬 실행

### 사전 준비

- Docker Desktop 및 Docker Compose
- PostgreSQL 데이터베이스
- 컨테이너를 사용하지 않는 경우 Java 17, Node.js 18 이상과 Python 3

### 환경 파일 준비

비밀값을 포함하는 환경 파일은 저장소에서 제외됩니다. 실행 전에 다음 파일을 직접 생성합니다.

JWT 서명 키는 `openssl rand -base64 32`처럼 암호학적 난수 생성기로 한 번 생성하고, 재시작·재배포 시에도 같은 값을 유지합니다. 생성한 값은 문서나 저장소에 기록하지 않습니다. Prometheus 수집 토큰(`ACTUATOR_SCRAPE_TOKEN`)도 `openssl rand -hex 32`로 만들어 같은 방식으로 관리합니다.

`backend/.env`

```env
SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/ezpay
SPRING_DATASOURCE_USERNAME=postgres
SPRING_DATASOURCE_PASSWORD=your-password
SPRING_PROFILES_ACTIVE=local
JWT_SECRET_BASE64=replace-with-base64-encoded-32-byte-or-longer-random-key
ACTUATOR_SCRAPE_TOKEN=replace-with-random-hex-token
SPRING_KAFKA_BOOTSTRAP_SERVERS=kafka:9092
SMTP_USERNAME=your-email@gmail.com
SMTP_PASSWORD=your-app-password
FRONTEND_BASE_URL=http://localhost:3000
```

`frontend/.env`

```env
VITE_API_BASE_URL=http://localhost:8081
```

`ai-category-server/config/.env`

```env
KAFKA_ENABLED=true
KAFKA_BOOTSTRAP_SERVERS=kafka:9092
AI_PRIMARY_PROVIDER=local
AI_FALLBACK_ENABLED=false
LM_STUDIO_BASE_URL=http://host.docker.internal:1234/v1
LM_STUDIO_MODEL=local-model
```

### 실행과 종료

```bash
./start.sh
```

| 서비스 | 로컬 주소 |
|---|---|
| Web UI | http://localhost:3000 |
| Backend API | http://localhost:8081 |
| AI Category API | http://localhost:8000 |
| MLflow | http://localhost:5001 |
| Prometheus | http://localhost:9090 |
| Alertmanager | http://localhost:9093 |
| Grafana | http://localhost:3001 |

```bash
./stop.sh
```

데이터 볼륨까지 함께 삭제하려면 `./stop.sh -v`를 사용합니다. 이 명령은 Kafka, MLflow와 모니터링 데이터를 복구할 수 없게 삭제하므로 주의해야 합니다.

### 운영 DB 없이 실행 (로컬 Postgres)

`backend/.env`에 설정한 외부 DB에 연결할 수 없을 때는 `docker-compose.localdb.yml`로 backend를 로컬 PostgreSQL 18에 붙입니다. `docker-compose.yml`과 `backend/.env`는 그대로 두고 DB 연결 정보만 덮어씁니다.

```bash
EZPAY_LOCAL_DB=1 ./start.sh
```

이미 떠 있는 스택에서 backend만 바꿀 때는 다음을 차례로 실행합니다.

```bash
docker compose -f docker-compose.yml -f docker-compose.localdb.yml up -d --wait postgres
docker compose -f docker-compose.yml -f docker-compose.localdb.yml up -d --no-deps backend
```

외부 DB에 다시 연결할 수 있게 되면 덮어쓰기 없이 backend를 다시 만들면 원래 DB로 돌아갑니다.

```bash
docker compose up -d --no-deps backend
```

- 빈 DB에서 시작하며 Flyway가 스키마를 만듭니다. 운영 데이터는 없습니다.
- 데이터는 `postgres-data` 볼륨에 남습니다. `EZPAY_LOCAL_DB=1 ./stop.sh -v`를 실행하면 함께 삭제됩니다.
- DB 포트는 외부에 열지 않습니다. 직접 볼 때는 `docker exec -it ezpay-postgres psql -U ezpay ezpay`를 사용합니다.

## 환경 설정

주요 설정은 코드에 저장하지 않고 환경변수로 주입합니다.

| 변수 | 설명 | 기본값 |
|---|---|---|
| `SPRING_DATASOURCE_URL` | PostgreSQL 연결 주소 | 로컬 PostgreSQL |
| `SPRING_DATASOURCE_USERNAME` | 데이터베이스 사용자 | `postgres` |
| `SPRING_DATASOURCE_PASSWORD` | 데이터베이스 비밀번호 | 로컬 개발값 |
| `JWT_SECRET_BASE64` | JWT 서명 키. 32바이트 이상의 난수를 Base64로 인코딩해 외부 secret으로 주입하며, 모든 backend 인스턴스와 재배포에서 동일하게 유지합니다 | 필수 |
| `JWT_KEY_ID` | 현재 JWT 서명 키의 식별자(`kid`). 키를 교체할 때마다 새로운 값을 사용합니다 | `primary` |
| `JWT_PREVIOUS_KEYS_BASE64` | 이전 JWT 검증 키 목록. `old-kid:base64;older-kid:base64` 형식이며 새 토큰 서명에는 사용하지 않습니다 | 미설정 |
| `JWT_ACCESS_TOKEN_SECONDS` | Access Token 유효시간(초) | `900` |
| `REFRESH_TOKEN_LIFETIME_DAYS` | 회전형 Refresh Token 유효기간(일) | `14` |
| `AUTH_COOKIE_SECURE` | JWT 쿠키의 Secure 속성. HTTPS 운영에서는 반드시 `true` | `true` (`local`은 `false`) |
| `AUTH_COOKIE_SAME_SITE` | JWT 쿠키의 SameSite 속성. CSRF 보호 도입 전에는 `Strict` 유지 | `Strict` |
| `REFRESH_COOKIE_SECURE` | HttpOnly Refresh Token 쿠키의 Secure 속성 | `true` (`local`은 `false`) |
| `REFRESH_COOKIE_SAME_SITE` | 프론트와 API가 서로 다른 사이트인 운영 환경의 Refresh Token 쿠키 정책 | `None` (`local`은 `Lax`) |
| `AUTH_DATA_CLEANUP_INITIAL_DELAY_MS` | 애플리케이션 시작 후 첫 인증 데이터 정리까지의 대기 시간(ms) | `60000` |
| `AUTH_DATA_CLEANUP_INTERVAL_MS` | 만료 인증 데이터 정리 주기(ms) | `21600000` (6시간) |
| `OAUTH_STATE_RETENTION_HOURS` | 만료된 OAuth state 추가 보존 시간 | `24` |
| `REFRESH_TOKEN_RETENTION_DAYS` | 만료된 Refresh Token 추가 보존 기간. 폐기된 토큰도 원래 만료 시점까지 유지해 재사용을 탐지합니다 | `7` |
| `EZPAY_KAFKA_ENABLED` | Kafka 사용 여부. `true`면 송금을 Kafka로 비동기 처리하고, `false`면 요청 안에서 바로 처리합니다(공개 배포) | `false` |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | Kafka 연결 주소 | `localhost:9092` |
| `SMTP_USERNAME` | 비밀번호 재설정 메일 발신 계정 | 필수 |
| `SMTP_PASSWORD` | 메일 계정 비밀번호 | 필수 |
| `ADMIN_ALERT_EMAIL` | 위험 거래 알림을 받을 관리자 이메일. 시스템 경보(Alertmanager)의 수신 주소 기본값으로도 쓰입니다 | `SMTP_USERNAME` |
| `ALERT_EMAIL_TO` | 시스템 경보 메일 수신 주소(선택). 지정하면 `ADMIN_ALERT_EMAIL`보다 우선합니다 | `ADMIN_ALERT_EMAIL` |
| `GRAFANA_ADMIN_PASSWORD` | Grafana 관리자 비밀번호. 최초 생성 시에만 적용됩니다 | `admin` |
| `MANAGEMENT_ENDPOINTS_INCLUDE` | 노출할 Actuator 엔드포인트. 공개 배포에서는 설정하지 않습니다 | `health,info` |
| `ACTUATOR_SCRAPE_TOKEN` | Prometheus가 `/actuator/prometheus` 호출 시 전용 헤더로 보내는 난수 토큰 | Prometheus 노출 시 필수 |
| `MANAGEMENT_HEALTH_MAIL_ENABLED` | 헬스 체크에 SMTP 연결 확인 포함 여부. SMTP가 막힌 환경에서는 켜지 않습니다 | `false` |
| `EMAIL_MAX_ATTEMPTS` | 이메일 최대 발송 시도 횟수 | `3` |
| `EMAIL_RETRY_DELAY_SECONDS` | 실패 후 재시도 대기 시간(초) | `60` |
| `KAKAO_CLIENT_ID` | 카카오 로그인 클라이언트 ID | 미설정 |
| `NAVER_CLIENT_ID` | 네이버 로그인 클라이언트 ID | 미설정 |
| `EZPAY_FDS_BLOCK_SCORE` | 위험 거래 차단 점수 | `80` |
| `EZPAY_FDS_REVIEW_SCORE` | 관리자 검토 점수 | `40` |
| `NVIDIA_API_KEY` | NVIDIA NIM 인증 키 | 미설정 |
| `SENTRY_DSN` | 오류 수집 서비스 연결 주소 | 미설정 |

### JWT 서명 키 무중단 교체

JWT 키를 한 번에 바꾸면 기존 Access Token이 모두 무효화됩니다. 다음 순서를 지키면 로그인과 송금 흐름을 중단하지 않고 교체할 수 있습니다.

1. 현재 `JWT_SECRET_BASE64`는 그대로 두고 `JWT_KEY_ID`만 고유한 값(예: `key-2026-12-a`)으로 설정해 먼저 배포합니다.
2. `JWT_ACCESS_TOKEN_SECONDS`보다 긴 시간 동안 기다려 `kid`가 없는 기존 Access Token이 모두 만료됐는지 확인합니다.
3. 새 난수 키와 새 키 ID를 생성합니다. 기존 키는 `JWT_PREVIOUS_KEYS_BASE64=이전-key-id:이전-base64-key`로 옮기고, 새 키를 `JWT_SECRET_BASE64`와 `JWT_KEY_ID`에 설정해 모든 백엔드 인스턴스를 같은 구성으로 배포합니다.
4. 기존 키로 발급된 Access Token의 최대 수명보다 긴 시간 동안 상태 코드와 인증 실패율을 관찰합니다.
5. 이전 키로 검증되는 토큰이 모두 만료된 뒤 `JWT_PREVIOUS_KEYS_BASE64`에서 해당 키를 제거하고 다시 배포합니다.

이전 키 목록은 검증에만 사용되며 새 토큰은 항상 현재 키로 서명됩니다. 키 값은 저장소, 배포 로그, 명령 기록에 남기지 않습니다. 키 교체 중 여러 백엔드 인스턴스의 현재 키 ID와 이전 키 목록이 다르면 요청이 인스턴스마다 성공하거나 실패할 수 있으므로 반드시 동시에 맞춥니다.

## CI/CD

Pull Request와 `main` 브랜치 Push 시 GitHub Actions가 프론트엔드 코드 검사·빌드와 백엔드 테스트를 수행합니다. `main` 브랜치의 CI가 성공한 경우에만 운영 환경 배포가 자동으로 시작됩니다. 문서, 부하테스트, 모니터링, 로컬 Compose 설정처럼 앱에 들어가지 않는 파일만 바뀐 Push는 CI와 배포를 모두 건너뜁니다(`ci.yml`의 `paths-ignore`).

```text
main Push → CI 성공 ┬→ Cloudflare Workers 프론트엔드 배포
                    ├→ home-server 백엔드 배포 (self-hosted runner)
                    └→ Render Deploy Hook을 통한 백엔드 배포
```

| 영역 | 배포 환경 | 배포 방식 |
|---|---|---|
| Frontend | Cloudflare Workers | GitHub Actions에서 빌드 후 Wrangler로 배포 |
| Backend (운영) | home-server Docker Compose | self-hosted runner에서 배포 스크립트 실행 |
| Backend (예비) | Render Web Service | GitHub Actions에서 Deploy Hook 호출 |
| Database (운영) | home-server 전용 PostgreSQL | 서버의 비밀값 파일로 연결 정보 주입 |
| Database (예비) | Neon PostgreSQL | Render 환경변수로 연결 정보 주입 |
| CI/CD | GitHub Actions | CI 성공 후 CD 실행 |

웹 사이트가 실제로 호출하는 백엔드(`VITE_API_BASE_URL`)는 `ezpay-api.devpathlab.com`입니다. 이 주소는 Cloudflare Tunnel을 거쳐 home-server의 Docker Compose 프로젝트 `ezpay-home`(백엔드와 전용 PostgreSQL)으로 연결됩니다. Render 백엔드는 예비로 함께 배포합니다.

home-server 배포는 그 서버에 설치한 GitHub Actions self-hosted runner(라벨 `home-server`, `ezpay-deploy`)가 `scripts/deploy-home-server.sh`로 수행합니다.

- 받은 커밋으로 `ezpay-home-backend:<커밋 7자리>` 이미지를 빌드합니다.
- `/opt/home-server/ezpay-deploy/compose.yml`의 이미지 태그를 바꾸고, 백엔드 컨테이너만 교체합니다. PostgreSQL은 건드리지 않습니다.
- 헬스 체크에 실패하면 이전 태그로 되돌립니다.
- 비밀값은 서버의 `/opt/home-server/secrets/ezpay/backend.env`(root 소유)에만 있고, GitHub에는 저장하지 않습니다.
- 저장소가 공개이므로 runner 작업은 `main` Push로 성공한 CI에서만 실행합니다. 외부 기여자의 PR 워크플로는 모두 승인을 거치도록 설정했습니다.

수동으로 배포해야 할 때는 home-server에서 저장소를 해당 커밋으로 checkout한 뒤 `scripts/deploy-home-server.sh <커밋 SHA>`를 실행합니다.

프론트엔드 빌드에는 배포된 백엔드 주소를 사용하고, 백엔드의 `CORS_ALLOWED_ORIGINS`에는 Cloudflare Workers 주소를 등록합니다. CD는 GitHub `production` 환경의 다음 설정을 사용합니다.

| 구분 | 이름 | 용도 |
|---|---|---|
| Secret | `CLOUDFLARE_API_TOKEN` | Cloudflare Workers 배포 권한 |
| Secret | `RENDER_DEPLOY_HOOK_URL` | Render 백엔드 배포 요청 |
| Variable | `CLOUDFLARE_ACCOUNT_ID` | Cloudflare 계정 식별자 |
| Variable | `VITE_API_BASE_URL` | 배포 백엔드 주소 |
| Variable | `VITE_KAKAO_CLIENT_ID` | 카카오 로그인 클라이언트 ID |
| Variable | `VITE_NAVER_CLIENT_ID` | 네이버 로그인 클라이언트 ID |

### 로컬 Jenkins 파이프라인

Jenkins는 공개 운영 배포와 분리된 로컬 CI/CD 환경으로 사용합니다. 프런트엔드 검사·빌드와 백엔드 테스트가 모두 성공하면 이 Mac에서 Docker Compose 스택을 다시 빌드하고 기동한 뒤 헬스 체크를 수행합니다.

```text
Checkout → Frontend CI → Backend CI → Docker Compose 배포 → Health Check
```

비밀 환경변수는 Git에 커밋하지 않습니다. Jenkins를 실행하는 사용자 계정에 다음 파일을 준비합니다.

```text
~/.jenkins/ezpay-env/backend.env
~/.jenkins/ezpay-env/frontend.env
~/.jenkins/ezpay-env/ai-category.env
```

Jenkins에서 Pipeline 작업을 만들고 **Pipeline script from SCM**을 선택한 뒤 저장소 URL과 `Jenkinsfile`을 지정합니다. `DEPLOY_LOCAL`을 끄면 테스트와 빌드만 수행합니다. 로컬 배포에는 실행 중인 Docker Desktop이 필요합니다.

## 개별 실행 및 테스트

### Backend

```bash
cd backend
./gradlew bootRun
./gradlew test
```

백엔드 테스트에는 송금 동시성, 계좌 잠금, 사용자 권한, 비밀번호 재설정, 위험 거래와 Kafka 실패 이벤트 처리가 포함됩니다. PostgreSQL 기반 테스트에는 Docker가 필요합니다.

### Frontend

```bash
cd frontend
npm ci
npm run start
npm run lint
npm run build
npm run test:e2e
```

### AI Category Server

```bash
cd ai-category-server
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## 사이트 장애 알림

`.github/workflows/uptime.yml`이 10분 간격으로 사이트와 백엔드에 접속합니다(GitHub 사정으로 늦어질 수 있음). 약 2분 동안 다섯 번 모두 실패하면 실행이 실패하고 GitHub가 이메일로 알립니다. 장애가 이어지면 6시간마다 다시 알리고, 복구는 메일로 알리지 않습니다. 알림을 시험하려면 Actions → Uptime → Run workflow에서 `simulate_outage`를 켭니다. 공개 저장소에 60일 동안 활동이 없으면 GitHub가 예약 실행을 끄므로 Actions 화면에서 다시 켜야 합니다.
