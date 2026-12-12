# ADR-0005: 운영 기본값 Thymeleaf 캐시 ON · Hibernate SQL/디버그 로그 OFF 전환

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-02 |
| 도메인 | common |
| 관심사 | 인프라 (Infrastructure) |
| 관련 ADR | [common/infrastructure/0001](0001-container-restart-deploy-pipeline.md) (컨테이너 배포), [stock/observability/0001](../../stock/observability/0001-trade-events-logger-and-bot-metrics.md) (거래 이벤트 로깅) |
| 관련 커밋 | — |

## Context — 무엇이 문제였나

- `application.yaml` 기본(운영) 문서에 개발용 설정 4건이 그대로 남아 있었다:
  - `spring.thymeleaf.cache: false` — 매 HTTP 요청마다 Thymeleaf 템플릿을 디스크/클래스패스에서 재파싱.
  - `spring.jpa.show-sql: true`, `hibernate.format_sql: true` — `logback-spring.xml` 의 `SQL_FILE` 격리를 우회해 매 쿼리마다 포맷된 SQL 을 `stdout`(Docker `json-file` 로그)으로 직접 출력.
  - `logging.level.me.singingsandhill.calendar: DEBUG`, `org.hibernate.SQL: DEBUG` (및 `logback-spring.xml` 의 `org.hibernate.orm.jdbc.bind: TRACE`) — 저사양 `e2-micro`(700m `mem_limit`) 운영 컨테이너에서 불필요한 CPU·디스크 I/O 유발.
- 라이브 실측 TTFB 가 공개 정적 콘텐츠 페이지에서도 590~1,110ms 수준으로 측정되었고, AdSense 크롤러·Core Web Vitals 및 배포 워밍업 지연에 악영향을 주었다.

## Decision — 무엇을 골랐나

- `application.yaml` 기본값을 **운영 안전값**으로 전환하고, 로컬 개발에서 필요 시 `.env` 환경변수로 오버라이드할 수 있게 열어 둔다:
  - `spring.thymeleaf.cache: ${THYMELEAF_CACHE:true}`
  - `spring.jpa.show-sql: ${JPA_SHOW_SQL:false}`
  - `spring.jpa.properties.hibernate.format_sql: ${JPA_FORMAT_SQL:false}`
  - `logging.level.me.singingsandhill.calendar: ${APP_LOG_LEVEL:INFO}`
  - `logging.level.org.hibernate.SQL: ${SQL_LOG_LEVEL:WARN}`
  - `logging.level.org.hibernate.orm.jdbc.bind: ${SQL_BIND_LOG_LEVEL:WARN}`
- `logback-spring.xml` 의 전용 채널(`me.singingsandhill.calendar.stock.trade` = `INFO` → `stock-events.log`, `me.singingsandhill.calendar.trading` = `DEBUG` → `crypto-trading.log`, `SQL_FILE` 어펜더 경로)은 유지해 거래 관측성 계약(`stock/observability/0001`)을 깨뜨리지 않는다.
- `.env.example` 에 로컬 개발용 주석 예시(`THYMELEAF_CACHE=false`, `JPA_SHOW_SQL=true` 등)를 추가한다.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 채택/기각 |
|---|---|---|
| 별도 `application-prod.yaml` 프로파일 분리 | 프로파일 분리 명확 | 현재 운영 컨테이너가 `default` 프로파일 단일 구성(`compose.yaml` 에 `SPRING_PROFILES_ACTIVE` 미주입)이라 누락 시 개발값으로 부팅되는 위험 → 기각 |
| **(선택) `application.yaml` 기본값을 운영 안전값 + 환경변수 오버라이드** | `default` 프로파일 그대로 안전, 서버 `.env` 수정 없이 즉시 효과, 로컬만 선택적 해제 가능 | 채택 |

## Consequences — 영향

- **긍정:** 운영 환경에서 요청당 템플릿 재파싱과 stdout SQL 폭주가 제거되어 TTFB·CPU·로그 용량이 절감된다.
- **주의:** 로컬에서 템플릿 핫리로드나 SQL 출력이 필요하면 `.env` 에 `THYMELEAF_CACHE=false`, `JPA_SHOW_SQL=true`, `SQL_LOG_LEVEL=DEBUG` 를 설정한다.
- **회귀 가드:** `ProductionConfigDefaultsTest` 가 `application.yaml` 첫 문서(기본 프로파일)의 캐시·SQL·로그 기본값과 `adsense.client` 빈 값 유지를 검증한다.

## References

- 관련 코드: `src/main/resources/application.yaml`, `.env.example`, `src/main/resources/logback-spring.xml`
- 관련 테스트: `src/test/java/me/singingsandhill/calendar/common/infrastructure/config/ProductionConfigDefaultsTest.java`
