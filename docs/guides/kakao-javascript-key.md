# 카카오 JavaScript 키 발급과 서버 등록 (카카오톡 공유)

일정 화면의 "카카오톡으로 보내기" 버튼은 `KAKAO_JAVASCRIPT_KEY` 가 있을 때만 나타난다(ADR datedate/ux/0008).
키가 없거나 SDK 를 못 불러오면 버튼이 숨겨지고 "링크 복사"만 남으므로, 키 등록 전에 배포해도 화면이 깨지지 않는다.

## 1. 키 확인 (카카오 디벨로퍼스)
1. https://developers.kakao.com → 로그인 → **내 애플리케이션** → 카카오 로그인에 쓰는 DateDate 앱 선택
   (로그인용 REST API 키 `KAKAO_CLIENT_ID` 와 같은 앱이어야 한다. 새 앱을 만들 필요 없음).
2. **[앱] > [플랫폼 키] > JavaScript 키** 값을 복사한다. 앱마다 하나씩 이미 발급돼 있다.
   - JavaScript 키는 웹 페이지 소스에 그대로 보이는 공개 키다. 보안은 아래 도메인 등록이 맡는다.
   - REST API 키·Client Secret·Admin 키와 헷갈리지 말 것. Admin 키는 절대 웹에 넣지 않는다.

## 2. 도메인 등록 (안 하면 공유창 오류 4011/4019 류)
1. **JavaScript SDK 도메인**: JavaScript 키 설정 화면에서 `https://datedate.site` 추가.
   로컬에서 시험하려면 `http://localhost:8081` 도 추가.
2. **[앱] > [제품 링크 관리] > [웹 도메인]**: `https://datedate.site` 추가.
   공유 카드의 링크(일정 주소)가 이 도메인이 아니면 카드는 도착해도 눌리지 않는다.
3. 콘솔 메뉴 이름은 카카오가 자주 바꾼다. 위치가 다르면 "JavaScript SDK 도메인", "웹 도메인" 으로 찾는다.

## 3. 서버에 등록 (GitHub Secrets 아님)
앱은 비밀값을 서버의 `~/apps/calendar/.env` 에서 읽는다(컨테이너에 `/app/.env` 로 읽기 전용 마운트,
`application.yaml` 의 `spring.config.import: optional:file:.env[.properties]`). GitHub Actions 는 이미지 빌드·SSH 배포만 하므로
GitHub Secrets 에 넣을 필요가 없다.

```bash
ssh <서버>
cd ~/apps/calendar
cp .env .env.bak-$(date +%F)          # 백업
printf '\nKAKAO_JAVASCRIPT_KEY=%s\n' '여기에_JavaScript_키' >> .env
grep -c '^KAKAO_JAVASCRIPT_KEY=' .env  # 1 이어야 한다(중복 줄 금지)
```
- 형식은 properties: `KEY=값`, 따옴표·공백 없이.
- 앱은 기동할 때 읽는다. Commit 248 을 배포하면 컨테이너가 새로 떠서 자동 반영된다. 이미 배포한 뒤 키만 넣었다면
  다음 배포 때 반영되거나, 즉시 필요하면 `docker compose ... restart app`(5분 안팎 503, 주말 새벽 권장).

## 4. 로컬 개발
프로젝트 루트 `.env`(커밋 금지)에 같은 줄을 넣고, 2-1 의 `http://localhost:8081` 등록 후 `./gradlew bootRun`.

## 5. 확인
1. 일정 페이지 소스에 `kakao_js_sdk/2.8.5/kakao.min.js` 가 보이는지.
2. 휴대폰(안드로이드·아이폰)에서 일정 페이지 → 노란 "카카오톡으로 보내기" → 친구/채팅방 선택 → 카드의 "투표하러 가기"가 일정으로 열리는지.
3. 카카오톡 안에서 링크를 연 상태(인앱 브라우저)에서도 2를 한 번 확인.
4. PC 에서는 버튼이 "링크 복사" 뒤에 있고, 누르면 카카오 웹 공유창(로그인 필요)이 뜬다.

## SDK 버전 올릴 때
`schedule/view.html` 의 src 버전과 `integrity` 를 같이 바꾼다. 해시는
`curl -s https://t1.kakaocdn.net/kakao_js_sdk/<버전>/kakao.min.js | openssl dgst -sha384 -binary | openssl base64 -A` 앞에 `sha384-` 를 붙인 값
(카카오 다운로드 페이지의 "SRI 태그 복사" 값과 같아야 한다).
