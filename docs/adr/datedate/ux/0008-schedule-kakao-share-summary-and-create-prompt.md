# ADR-0008: 일정 화면 카카오톡 공유·응답 현황·결과 보내기·만들기 유도 + 공유 미리보기(OG) 개선

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-19 |
| 도메인 | datedate |
| 관심사 | UX / 공유·성장 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 248 |
| 관련 이슈 | modutime 검색 순위 역전 전략 — `docs/seo/2026-12-19-kakao-share-feasibility.md` |

## Context — 무엇이 문제였나
- 일정 874개·참여자 2,435명(2026-07) → 일정당 평균 2.8명. 공유가 덜 되고, 참여자가 다음에 만드는 사람이 되는 고리가 약하다.
- 공유 수단은 "링크 복사"뿐(복사 → 카톡 열기 → 방 고르기 → 붙여넣기). 카톡 미리보기 제목엔 브랜드가 없었다.
- 모바일에서 어느 날이 가장 많이 되는지 보려면 히트맵 35칸을 훑어야 했다.

## Decision — 무엇을 골랐나
1. OG: og:title `"{owner}님의 {y}년 {m}월 약속 날짜 투표 | DateDate"`, og:description = 일정 설명(한 줄로 접어 80자) 또는 참여 안내 문구. 바뀌는 숫자는 넣지 않음(카카오 미리보기 캐시).
2. 카카오톡 공유 버튼(Kakao JS SDK 2.8.5, SRI 고정, 일정 화면에서만): 키(`KAKAO_JAVASCRIPT_KEY`)가 있고 SDK 초기화에 성공할 때만 노출. 터치 기기는 카카오 버튼이 먼저, PC 는 링크 복사가 먼저. GA `link_shared` share_method `kakao`.
3. 응답 현황(참여자 2명 이상): `N명 중 M명 골랐어요`/`추가된 N명 모두 골랐어요` + 2명 이상 겹친 최다 날짜(최대 2개, 탭하면 그 칸으로 이동). 새 입력 칸 없이 기존 selections 로 계산.
4. 결과 보내기: 터치 기기+SDK 는 카톡 텍스트 메시지, 그 외는 문장+링크를 클립보드로. share_method `kakao_result`/`clipboard_result`.
5. 만들기 유도: 저장 성공 직후 일정마다 한 번, 이 기기에서 만든 일정이면 숨김. 헤더의 일정 만들기 모달을 연다. GA `create_cta_shown`/`create_cta_clicked`. — **이동 대상은 [0009](0009-post-vote-create-cta-to-home-start-form.md) 로 대체**(홈 시작 폼 + `schedule_created` `entry_point`).

## Consequences
- 외부 스크립트가 일정 화면에 하나 늘어난다(키가 없으면 0). SRI 로 변조를 막고, 차단되면 기능 저하 없이 링크 복사만 남는다.
- 카카오 콘솔에 JavaScript SDK 도메인(https://datedate.site) 등록이 전제. 키는 공개 키라 비밀이 아니지만 운영값이라 서버 `.env` 로 주입.
- 측정: 도입 전후 4주 일정당 참여자(기준 2.8), 2명 이상 일정 비율, share_method 별 건수, CTA 클릭→생성. 4주 후 일정당 3.3 미만이면 SDK 를 걷고 OG 개선만 남긴다.

## Alternatives
- 예상 인원 입력 칸: 생성 폼 이탈 위험 — 보류. 메일 알림: 개인정보 범위 확대·발송 신뢰도 — 보류.
- Web Share API 만 쓰기: 키 불필요하지만 카톡이 바로 안 보이고 카카오톡 인앱 브라우저 지원이 불확실 — 대신 SDK 실패 시 복사로 폴백.
- 한글 브랜드 표기: "데이트" 가 연애 검색어와 섞여 기각.
