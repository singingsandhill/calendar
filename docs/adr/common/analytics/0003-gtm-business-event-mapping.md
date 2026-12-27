# ADR-0003: GTM 에서 {{Page URL}} 이벤트 태그를 지우고 dataLayer 업무 이벤트 13종을 한 태그로 GA4 에 보낸다

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-11-30 |
| 도메인 | common |
| 관심사 | 관측성 (이벤트 수집) |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 참고 (GTM 은 컨테이너 버전 4 로 게시) |
| 관련 이슈 | — |

## Context — 무엇이 문제였나

- GTM `GTM-PFPKQT7W` 의 `Google 애널리틱스 GA4 이벤트` 태그가 **이벤트 이름 `{{Page URL}}`** 로 모든 페이지 초기화 시 실행되고 있었다.
  BigQuery 5~8월 기준 page_view 22,977건마다 URL 이름 이벤트가 1건씩 더 생겨 이벤트 이름이 2,265종, 최근 28일 GA4 에서도 1,280종이었다.
  전체 이벤트의 약 30%가 분석 불가 데이터였고, owner 슬러그(사람 이름일 수 있음)가 이벤트 **이름**으로 노출됐다.
- 코드는 dataLayer 업무 이벤트 13종(`schedule_created` … `description_saved`)을 push 하지만 받는 트리거가 없어 GA4·BigQuery 에 **0건**이었다.
- 같은 태그 ID(`G-ERBDZ6V6VN`)의 Google 태그가 `GA4`·`Google 태그` 두 개로 중복돼 있었다(페이지뷰 중복은 2% 수준).
- GA4 맞춤 측정기준은 0개였다(문서의 "기존 12개" 기술과 불일치).

## Decision — 무엇을 골랐나

- `{{Page URL}}` 이벤트 태그와 중복 Google 태그 `GA4` 를 삭제한다.
- Custom Event 트리거 1개(정규식, 코드의 13개 이벤트 이름) + GA4 이벤트 태그 1개(이벤트 이름 `{{Event}}`, 매개변수 21개를 Data Layer 변수로 매핑).
- 구성은 `docs/data-analysis/gtm/business-events-import.json` 으로 버전 관리하고 GTM "컨테이너 가져오기 → 병합(충돌 시 이름 변경)" 으로 반영한다. 이벤트·매개변수를 추가하면 이 파일과 정규식을 같이 고친다.
- GA4 맞춤 정의는 분석에 쓰는 것만: 측정기준 7(schedule_id, target, action, share_method, is_owner, category, owner_id_hash), 측정항목 3(days_count, participant_count, participant_count_after).
  **owner_id 원문은 등록하지 않는다** — 이벤트 매개변수로는 BigQuery 에 남는다(이미 page_location 에 있는 값).
- 후속 추가(2026-12-20): 이벤트 `create_cta_shown`·`create_cta_clicked`(정규식 15개), 매개변수·측정기준 `entry_point`(DLV 22) — [datedate/ux/0009](../../datedate/ux/0009-post-vote-create-cta-to-home-start-form.md).

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 기각 이유 |
|---|---|---|
| 이벤트별 태그 13개 | 이벤트마다 필요한 매개변수만 | 유지 비용. 이벤트 추가 때마다 태그 추가 |
| 코드에서 gtag('event') 직접 호출 | GTM 의존 제거 | 13개 push 지점 수정 + GTM 과 이중 경로 |
| **트리거 1 + 태그 1 + DLV 21 (선택)** | 코드 무변경, 파일 하나로 재현 가능 | GTM 데이터 모델이 키를 유지하므로 뒤 이벤트에 앞 이벤트의 매개변수가 남을 수 있다 |

## Consequences — 영향

- **긍정:** 이벤트 이름 공간이 정상화되고, 참여·투표·공유 행동이 GA4·BigQuery 에 쌓인다.
- **부정:** dataLayer 키 유지 때문에 예: `vote_cast` 에 앞선 `schedule_viewed` 의 `participant_count` 가 따라붙을 수 있다 —
  **매개변수 분석은 항상 event_name 으로 거른다.** GA4 맞춤 측정항목도 이벤트 필터와 함께 쓴다.
- **부정:** 주요 이벤트(`schedule_created`)는 이벤트가 처음 수신된 뒤에만 GA4 관리 화면에서 별표로 지정할 수 있다 — 수신 후 수동 지정.
- **후속:** 2026-11-30 이전 원시 데이터의 URL 이름 이벤트는 마트 갱신 SQL 이 `STARTS_WITH(event_name, 'http')` 로 제외한다([0001](0001-ga4-bigquery-sandbox-pipeline.md)).

## References

- GTM 가져오기 파일: `docs/data-analysis/gtm/business-events-import.json`
- dataLayer push 지점: `docs/data-analysis/01-current-state.md` §9
