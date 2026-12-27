# Schedule Presentation Layer

REST API in `api/`, MVC controllers in `controller/`. DTOs are records with `from()` factory methods. `@Valid` on all `@RequestBody` parameters.

## 일정 화면 공유 (ADR datedate/ux/0008)
- `ScheduleController` 가 `kakao.share.javascript-key`(env `KAKAO_JAVASCRIPT_KEY`)를 `kakaoJavascriptKey` 로 넘긴다. 비어 있으면 카카오 버튼·SDK 미렌더(링크 복사만).
- 카카오 SDK 는 `schedule/view.html` 에만, 버전 고정 + SRI. 버전을 올리면 integrity 를 다시 계산한다.
- og:title 에 브랜드, og:description 은 일정 설명(공백 접기, 80자) — `SeoService.getScheduleSeo(.., description)`. 카카오가 미리보기를 캐시하므로 참여 인원 같은 바뀌는 값은 넣지 않는다.
- `js/schedule/` 에 모듈을 추가하면 `schedule/view.html` 의 import map 에도 추가한다 — 빠지면 배포 뒤 옛 캐시와 섞여 화면이 멈춘다(`ScheduleModuleImportMapTest`, ADR datedate/frontend/0001).
- 응답 현황·결과 보내기(`js/schedule/summary.js`), 저장 직후 만들기 유도(`cta.js` — 홈 시작 폼으로 보내고 `schedule_created` 에 `entry_point=post_vote_cta`, ADR datedate/ux/0009), 공유(`share.js`)는 클라이언트 계산. 참여자 자가 추가 구조라 "모두 응답" 을 단정하지 않고 "추가된 N명" 으로 쓴다.

## 일정 화면 편집 모드 (ADR datedate/domain/0017)
- 구역(`.participant-section`·`.location-section`)의 `edit.toggle` 이 `is-editing` 클래스를 켜고, 투표/삭제 버튼 전환은 CSS 가 한다(`js/schedule/edit.js`).
- 삭제 버튼 마크업은 서버 렌더(`view.html`)와 JS(`utils.js` `deleteButtonHtml`) 두 곳이다. 이름이 속성값에 들어가므로 JS 쪽은 따옴표까지 이스케이프한다.

## 일정 화면 이름 기억·미저장 확인·투표 표시
- 고른 참여자 ID 는 localStorage `datedate.participant.<scheduleId>` 에 둔다(`participants.js`). 저장 항목을 늘리면 `/privacy` 문구(`privacy.section.cookies.item5`)도 고친다.
- 화면을 새로 여는 코드는 `location.reload()` 대신 `unsaved.js` 의 `reloadPage()` 를 쓴다. 이름 전환·참여자 추가처럼 고른 날짜가 사라지는 동작은 먼저 `confirmDiscard()` 로 묻는다.
- 투표 버튼 글자는 `voting.js` `refreshVoteButtons()` 한 곳에서 정한다. 항목이나 표를 바꾸면 이 함수를 부른다.

## 일정 삭제·되돌리기 (ADR datedate/domain/0018)
- 대시보드의 접힌 "최근 삭제한 일정" 에서 `POST /api/owners/{ownerId}/schedules/deleted/{scheduleId}/restore`. 그 달에 새 일정이 있으면 409 `SCHEDULE_RESTORE_CONFLICT`.

## 리캡 공유
- `POST /recap/{year}/share` 는 `X-Requested-With: fetch` 가 있으면 JSON, 없으면 기존 리다이렉트. 공개 공유 화면에는 함께한 사람 이름을 넣지 않는다.
