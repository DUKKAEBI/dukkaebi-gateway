# dukkaebi-gateway

포트 8080에서 요청을 받아 아래 경로로 전달합니다.

[SecurityConfig](src/main/java/com/ducami/gateway/config/SecurityConfig.java)에서 JWT 필터 체인을 구성하고 [PathConfig](src/main/java/com/ducami/gateway/config/PathConfig.java)에서 HTTP 메서드별 공개 경로와 역할을 선언합니다. JWT 검증과 오류 응답은 `common-security`를 사용합니다. 로컬에서는 같은 상위 폴더의 `dukkaebi-common`을 사용하고, 독립 빌드는 GitHub Packages의 `commonVersion`을 사용합니다.

| 경로 | 서비스 | 기본 주소 |
| --- | --- | --- |
| /api/v1/auth/**, /api/v1/users/** | auth-service | AUTH_SERVICE_URL=http://localhost:8088 |
| /api/v1/submissions/** | submission-service | SUBMISSION_SERVICE_URL=http://localhost:8082 |
| /api/v1/problems/** | problem-service | PROBLEM_SERVICE_URL=http://localhost:8083 |

회원가입, 로그인, 이메일 인증·중복 확인, 계정 복구, 토큰 재발급과 문제 목록·상세 GET 요청은 로그인 없이 사용할 수 있습니다. 관리자 경로와 문제 POST·PUT·PATCH·DELETE 요청에는 ADMIN 역할이 필요합니다. 나머지 경로는 인증이 필요합니다. 개별 리소스의 소유권과 공개 여부는 데이터를 소유한 서비스가 판단합니다.

게이트웨이는 auth의 공개키로 JWT의 서명, 발급자, 대상 API와 만료를 검증합니다. `sub`는 양의 `Long` 회원 ID를 담은 문자열이어야 합니다. JWT의 필수 `roles` 배열을 Spring Security 권한으로 변환하고 원래 Bearer 토큰을 전달합니다. 외부 요청의 X-User-Id, X-User-Role, X-User-Roles 헤더는 제거합니다.

[RedisJwtAuthenticationConverter](src/main/java/com/ducami/gateway/config/RedisJwtAuthenticationConverter.java)는 JWT 검증 후 Redis의 `auth:sessions:{userId}`에서 `sid`에 해당하는 역할을 비동기로 읽습니다. Auth로 보내는 요청도 같은 검사를 거칩니다. 로그인 폐기와 역할 불일치는 401, 권한 부족은 403, Redis 조회 장애는 503입니다. 로그인 없이 접근 가능한 경로에 Bearer를 보내면 토큰 검증을 수행합니다.

## 로컬 실행

`make dev`는 Redis 읽기 계정을 주입합니다. 개별 실행 시 기본값은 `localhost:16379`와 `REDIS_USERNAME=reader`입니다. `REDIS_PASSWORD`에는 인프라의 `REDIS_READER_PASSWORD`를 설정합니다.

```bash
cp .env.example .env
./gradlew check bootJar
scripts/run-local.sh
```

`JWT_ISSUER`는 auth의 발급자 값과 동일하게 설정합니다. 브라우저가 다른 포트에서 실행되면 `GATEWAY_CORS_ORIGINS`에 허용할 프런트 주소를 쉼표로 나열합니다. 로컬 프로필 기본값은 localhost의 5173, 5174 포트입니다. downstream 응답 헤더 대기 시간 기본값은 30초이고 `SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_RESPONSETIMEOUT`으로 변경할 수 있습니다.
