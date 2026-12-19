# Schedule Presentation Layer

REST API in `api/`, MVC controllers in `controller/`. DTOs are records with `from()` factory methods. `@Valid` on all `@RequestBody` parameters.

## 일정 화면 공유 (ADR datedate/ux/0008)
- `ScheduleController` 가 `kakao.share.javascript-key`(env `KAKAO_JAVASCRIPT_KEY`)를 `kakaoJavascriptKey` 로 넘긴다. 비어 있으면 카카오 버튼·SDK 미렌더(링크 복사만).
- 카카오 SDK 는 `schedule/view.html` 에만, 버전 고정 + SRI. 버전을 올리면 integrity 를 다시 계산한다.
- og:title 에 브랜드, og:description 은 일정 설명(공백 접기, 80자) — `SeoService.getScheduleSeo(.., description)`. 카카오가 미리보기를 캐시하므로 참여 인원 같은 바뀌는 값은 넣지 않는다.
- 응답 현황·결과 보내기(`js/schedule/summary.js`), 저장 직후 만들기 유도(`cta.js`), 공유(`share.js`)는 클라이언트 계산. 참여자 자가 추가 구조라 "모두 응답" 을 단정하지 않고 "추가된 N명" 으로 쓴다.
