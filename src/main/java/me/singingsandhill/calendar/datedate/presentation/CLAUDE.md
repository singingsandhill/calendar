# Schedule Presentation Layer

REST API in `api/`, MVC controllers in `controller/`. DTOs are records with `from()` factory methods. `@Valid` on all `@RequestBody` parameters.

## 일정 화면 공유 (ADR datedate/ux/0008)
- `ScheduleController` 가 `kakao.share.javascript-key`(env `KAKAO_JAVASCRIPT_KEY`)를 `kakaoJavascriptKey` 로 넘긴다. 비어 있으면 카카오 버튼·SDK 미렌더(링크 복사만).
- 카카오 SDK 는 `schedule/view.html` 에만, 버전 고정 + SRI. 버전을 올리면 integrity 를 다시 계산한다.
- og:title 에 브랜드, og:description 은 일정 설명(공백 접기, 80자) — `SeoService.getScheduleSeo(.., description)`. 카카오가 미리보기를 캐시하므로 참여 인원 같은 바뀌는 값은 넣지 않는다.
- 응답 현황·결과 보내기(`js/schedule/summary.js`), 저장 직후 만들기 유도(`cta.js` — 홈 시작 폼으로 보내고 `schedule_created` 에 `entry_point=post_vote_cta`, ADR datedate/ux/0009), 공유(`share.js`)는 클라이언트 계산. 참여자 자가 추가 구조라 "모두 응답" 을 단정하지 않고 "추가된 N명" 으로 쓴다.

## 일정 화면 편집 모드 (ADR datedate/domain/0017)
- 구역(`.participant-section`·`.location-section`)의 `edit.toggle` 이 `is-editing` 클래스를 켜고, 투표/삭제 버튼 전환은 CSS 가 한다(`js/schedule/edit.js`).
- 삭제 버튼 마크업은 서버 렌더(`view.html`)와 JS(`utils.js` `deleteButtonHtml`) 두 곳이다. 이름이 속성값에 들어가므로 JS 쪽은 따옴표까지 이스케이프한다.
