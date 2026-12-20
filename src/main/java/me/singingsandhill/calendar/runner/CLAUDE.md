# Runner Module

Running crew (97 Runners) attendance management. Domain: `Run (1) -- (*) Attendance`.

> 결정 근거: [`docs/adr/runner/`](../../../../../../../docs/adr/runner/) — anonymous
> 런 생성 vs 어드민 전용 삭제 정책.

- 런 생성 / 출석 마킹은 인증 없이 가능 (서버 비용 절감 + 가입 마찰 제거,
  [ADR-0001](../../../../../../../docs/adr/runner/0001-anonymous-run-creation.md)).
- 출석 삭제 / 어드민 행위는 ROLE_ADMIN 폼 로그인
  ([ADR-0002](../../../../../../../docs/adr/runner/0002-attendance-deletion.md)).
- 어드민 자격증명: `runner.admin.username` / `runner.admin.password` 프로퍼티.
  운영 환경에선 환경변수로 주입.
- 공지 이미지 생성기 `/runners/announce`: 크루 템플릿 4종(`static/image/announce/*.webp`, 1080×1350 — 정기런 포스터
  초록·보라, 상세 안내, 월간 일정표) 위에 `static/js/announce-generator.js` 가 **브라우저 캔버스**로 글씨를 그려 PNG 로
  내려받는다(서버 렌더 없음 — 서버에 글꼴 설치 불필요). 배경 URL 은 템플릿 라디오의 `data-bg`(콘텐츠 해시 경로)에서 읽는다.
  글씨 좌표·크기는 크루가 실제로 올린 게시물에서 잰 값이고, 글꼴은 픽셀 겹침률로 골랐다 — 한글·상세 안내 Pretendard
  (이 페이지만 렌더 차단 stylesheet), 포스터 숫자 Anton, 월 약어 Alumni Sans 900. 뒤의 둘은 `static/css/fonts/`(OFL 동봉)
  자체 호스팅·`runners.css` `@font-face` — `runners.` 서브도메인은 `/css/` 등 정적 접두사만 같은 출처로 서빙하므로
  (`HostRoutingFilter`) 글꼴을 다른 경로에 두면 메인 호스트로 301 돼 교차 출처 글꼴 로드가 막힌다 (`RunnerAnnouncePageTest`).
