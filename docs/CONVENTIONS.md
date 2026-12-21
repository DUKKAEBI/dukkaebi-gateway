> **Gateway note**: 이 저장소는 라우팅 전용(Spring Cloud Gateway WebFlux)이라 헥사고날 규칙은 적용하지 않고 `GatewayArchitectureTest`만 적용한다. 아래는 서비스 공통 컨벤션(템플릿 복사본)이다.

# Dukkaebi 서비스 컨벤션 / 아키텍처 (헥사고날)

> 이 문서의 규칙 중 **구조 규칙은 ArchUnit(`HexagonalArchitectureTest`)이 `./gradlew build`에서 강제**한다.
> 모든 서비스는 `dukkaebi-spring-template`에서 `scripts/new-service.sh`로 생성한다.

## 1. 저장소 / 버전
- 폴리레포: 서비스 1개 = 저장소 1개. 공통 *비즈니스* 코드는 공유하지 않는다 (공통 스타터는 중복이 확인된 뒤 분리).
- 버전은 `gradle.properties`에서만 관리: Java 21 (Temurin), Spring Boot 4.0.10, Spring Cloud 2025.1.5, Gradle 9.x(wrapper), Kotlin DSL, Jar.
- 패키지: `com.ducami.<service>` (service = `auth`, `problem`, `submission`, `gateway` …).
- 문자셋 UTF-8, 시간은 UTC로 저장.

## 2. 패키지 구조
```
com.ducami.<service>
├─ <Service>Application
├─ config/                     # Spring 설정(보안, 메시징 토폴로지 등). 아무도 config를 참조하지 않는다.
├─ domain/                     # 순수 Java. Spring/JPA/Jackson 금지
│  ├─ model/                   # Aggregate, VO (예: User, UserId, Email)
│  ├─ event/                   # *Event record
│  └─ exception/               # DomainException 계열
├─ application/
│  ├─ port/in/                 # *UseCase(쓰기) / *Query(읽기) + Command/Result record
│  ├─ port/out/                # Load*Port / Save*Port / Publish*Port
│  └─ service/                 # *Service (UseCase 구현). @Transactional은 여기에만
└─ adapter/
   ├─ in/web/                  # *Controller, 요청/응답 DTO, GlobalExceptionHandler
   ├─ in/messaging/            # *Listener
   ├─ out/persistence/         # *JpaEntity, *JpaRepository, *PersistenceAdapter, mapper
   ├─ out/client/              # 타 서비스 호출 (RestClient) -> Load*Port 구현
   └─ out/messaging/           # *EventPublisher -> Publish*Port 구현
```

## 3. 의존 규칙 (ArchUnit 강제)
| 규칙 | 설명 |
|---|---|
| domain → 아무것도 모름 | `application`, `adapter`, `config`, Spring, jakarta, Hibernate, Jackson 의존 금지 |
| application → domain + port만 | `adapter`, `config` 금지. Spring web/http/data/amqp/jdbc, JPA 금지 (`@Service`, `@Transactional`만 허용) |
| adapter.in → port.in만 | `adapter.out`, `application.service`, `port.out` 직접 의존 금지 |
| adapter.out → port.out 구현 | `adapter.in`, `application.service`, `port.in` 의존 금지 |
| 네이밍 | port.in: `*UseCase`/`*Query`(interface), port.out: `*Port`(interface), service: `*Service`, event: `*Event`, controller: `*Controller`(adapter.in.web), JPA 엔티티: `*JpaEntity`(adapter.out.persistence) |
| `@Transactional` | `application.service`에서만 |

## 4. 변환 / DTO
계층마다 별도 모델을 쓴다: web Request DTO → Command → Domain → JpaEntity. 변환은 각 어댑터의 mapper가 맡는다 (도메인이 JPA 어노테이션을 갖지 않는다).

## 5. 예외 / 에러 응답

게이트웨이가 대상 서비스의 호스트 이름을 확인할 수 없거나 연결이 거부되면 HTTP 503과 아래 본문을 반환한다. 대상 서비스의 응답 헤더를 제한 시간(기본 30초) 안에 받지 못하면 HTTP 504와 오류 코드 `GATEWAY_TIMEOUT`을 반환한다. 두 경우 모두 `error.timestamp`는 UTC 시각이며, 값이 없는 `data`와 `detail`은 생략한다.

```json
{
  "success": false,
  "error": {
    "code": "SERVICE_UNAVAILABLE",
    "message": "요청한 서비스에 연결할 수 없습니다.",
    "timestamp": "2026-11-30T00:00:00Z"
  }
}
```

대상 서비스가 직접 보낸 성공·오류 응답은 해당 HTTP 상태와 본문을 그대로 전달한다.

## 6. API
- 경로 `/api/v1/<resources>` (복수형, kebab-case). 생성 201, 조회 200, 없음 404, 검증 실패 400.
- 게이트웨이 라우팅: `/api/v1/auth/**`, `/api/v1/users/**`→auth(8088), `/api/v1/submissions/**`→submission(8082), `/api/v1/problems/**`→problem(8083).

## 7. 서비스 간 통신
- 동기: `RestClient` 사용, 호출은 반드시 `out/client` 어댑터(= `Load*Port` 구현) 안에서만. 타 서비스 DB 직접 접근 금지, 타 서비스 엔티티는 `userId` 같은 ID로만 참조.
- 비동기(RabbitMQ): exchange `dukkaebi.events`(topic), routing key `<aggregate>.<past-verb>` (`submission.created`, `user.updated`, `judge.completed`), queue `<consumer-service>.<routing-key>` (예: `problem-service.submission.created`). 메시지는 JSON, 소비자는 자기 쪽 DTO로 역직렬화(타입 헤더에 의존하지 않음). 이후 DLQ/Outbox 도입.

## 8. 설정 / 비밀
- `application.yml`(공통), `application-local.yml`, `-dev`, `-prod`. 기본 프로필은 `local`.
- 비밀값(DB 비밀번호, RabbitMQ 계정, JWT 키)은 **환경변수만**, 기본값 없음. 저장소에는 `.env.example`만 커밋, `.env`는 git 제외.
- Spring은 `.env`를 자동으로 읽지 않는다 → `scripts/run-local.sh`(export 후 bootRun) 또는 IDE/Compose로 주입.
- 환경변수: `SERVER_PORT, DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD, RABBITMQ_HOST, RABBITMQ_PORT, RABBITMQ_USER, RABBITMQ_PASSWORD`.
- DB: 서비스당 database+계정 1개 (`auth_db/auth_svc`, `problem_db/problem_svc`, `submission_db/submission_svc`). 스키마 변경은 Flyway(`db/migration/V<n>__<desc>.sql`)만, `ddl-auto: validate`.

## 9. 코드 스타일 / Git
- Java는 공백 4칸으로 들여쓰고 이어지는 줄은 8칸을 사용한다. IDE는 `.editorconfig`, Spotless는 Google Java Format의 AOSP 스타일을 적용한다. `./gradlew spotlessApply`로 정렬하고 CI는 `spotlessCheck`로 검사한다.
- 브랜치: `main`, `develop`, `feat/{issue}-{desc}`, `fix/{issue}-{desc}`, `chore/{desc}`. 커밋: Conventional Commits. PR은 최소 1명 리뷰, Squash merge.
- 테스트: domain=순수 단위 테스트, application=포트 mock, adapter=slice/통합(Testcontainers 도입 예정), 구조=ArchUnit.
- 테스트 클래스 `*Test`, 메서드는 동작을 설명하는 이름.

## 10. 새 서비스 만들기
```bash
scripts/new-service.sh judge 8084 --with amqp     # 로컬 git init만 수행, 원격 없음
```
