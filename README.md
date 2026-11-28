# dukkaebi-gateway

Port `8080` · package `com.ducami.gateway` · Spring Cloud Gateway (WebFlux), static routes.

| Path | Target | Env var (default) |
|---|---|---|
| `/api/v1/users/**` | user-service | `USER_SERVICE_URL` (`http://localhost:8081`) |
| `/api/v1/submissions/**` | submission-service | `SUBMISSION_SERVICE_URL` (`http://localhost:8082`) |
| `/api/v1/problems/**` | problem-service | `PROBLEM_SERVICE_URL` (`http://localhost:8083`) |

```bash
cp .env.example .env
./gradlew build
scripts/run-local.sh
```
