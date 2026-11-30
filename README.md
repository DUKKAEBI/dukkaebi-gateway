# dukkaebi-gateway

Port `8080` · package `com.ducami.gateway` · Spring Cloud Gateway (WebFlux), static routes.

| Path | Target | Env var (default) |
|---|---|---|
| `/api/v1/users/**` | user-service | `USER_SERVICE_URL` (`http://localhost:8081`) |
| `/api/v1/submissions/**` | submission-service | `SUBMISSION_SERVICE_URL` (`http://localhost:8082`) |
| `/api/v1/problems/**` | problem-service | `PROBLEM_SERVICE_URL` (`http://localhost:8083`) |

The gateway waits up to 30 seconds for downstream response headers. To change this limit for all three routes, set `SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_RESPONSETIMEOUT` to a duration such as `10s`.

```bash
cp .env.example .env
./gradlew build
scripts/run-local.sh
```
