### =====================================================================
### git-commit.md — 멀티-PR 커밋 시퀀스 (Windows 호환 형식)
###
### 형식
### - cmd.exe / PowerShell / Git Bash 모두 동작.
### - git add 는 한 줄 (백슬래시 줄바꿈 X), 멀티라인 메시지는 -m 여러 번.
### - 따옴표는 모두 큰따옴표("); cmd.exe 는 작은따옴표 미지원.
###
### 작성 원칙 (이번 정리에서 적용)
### 1) 동일 파일이 여러 커밋에 등장할 때, working-tree 일괄 보유 환경에서는
###    git add -p 없이 분리 커밋 불가. 따라서 "처음 등장하는 커밋이 그 파일을
###    소유" (= 이후 커밋의 add 목록에서 제거). 흡수된 변경은 각 커밋의
###    "주의:" 주석에 명시.
### 2) 모든 파일이 흡수되어 빈 add 목록이 되는 커밋은 삭제 + 흡수처에 메모.
### 3) 이미 main 에 들어간 커밋은 ✅ DONE 마커만 남기고 실행 블록 제거.
### 4) git status 에 있지만 어느 커밋에도 없던 누락 파일은 가장 의미가 가까운
###    커밋에 편입 (특히 Reserved Owner ID 관련 + CLAUDE.md / ADR).
### =====================================================================

# =====================================================================
# 완료 기록 (2026-12-20 정리)
# =====================================================================
# Commit 166~244, 246~248 은 main 에 커밋 완료(마지막 053c2c1, 2026-12-19). 실행 블록은 삭제했다 — 내용은 git log·각 ADR 참고.
#   정리 전 전체본: build/git-commit.md.bak-2026-12-20 (로컬 백업, 커밋 대상 아님).
# 라이브 확인(2026-12-20): 242(/runners 301·/stock 404)·244(홈 제목)·246(/updates 200)·248(share.js 200) 배포됨.
#   245(runners 공지 생성기)는 커밋 전이라 미배포, 236(2주차 가이드)도 미배포.
# build/commit-24x-*.patch 5개는 해당 커밋이 끝나 더 이상 쓰지 않는다.
# 어느 커밋에도 없는 미추적 파일: docs/stock/todo.md(주식 봇 재보정 백로그), package-lock.json(87B, 루트 npm 실수 산물로 보임 — 커밋하지 말 것).

# 권장 실행 순서: 245 -> 249 -> 250 -> 251 -> 252 -> 253 -> 236 (236 은 배포 시점에 맞춰). 문서 커밋끼리는 순서 무관이고,
#   git-commit.md 는 먼저 실행한 커밋에 들어간다.

# Commit 245 — complete() feat(runners): 공지 이미지 생성기를 크루 템플릿 4종 위 글씨 입력으로 교체 — 236 과 파일 겹침 없음(git-commit.md 제외)이라 순서 무관, 236 보다 먼저 실행하면 git-commit.md 는 여기에 들어간다
# 배경: /runners/announce 는 흰 배경 + crew_logo.png 위에 날짜·시간·장소를 찍는 1080x1080 생성기였다. 크루가 실제로 올리는 게시물(카카오톡 공유본 5장,
#   1080x1350)은 Gemini 로 만든 템플릿 4장(정기런 포스터 초록·보라, DATE/PLACE/PACE/JOIN 상세 안내, 월간 일정표 — 원본 1790x2240 PNG 합 15MB)에
#   글씨를 얹은 것이라, 사용자 요청으로 그 템플릿 위에 글씨를 입력하도록 교체했다. 사용자 추가 요청: 글꼴 최대한 유사하게, Ubuntu 서버 배포 고려.
# 서버 배포 고려: 그리기는 브라우저 캔버스라 서버(Docker/Ubuntu)에 글꼴 설치가 필요 없다. 새 글꼴 2종은 jar 정적 리소스로 같이 배포해 기기 OS·외부 CDN 과 무관.
#   Pretendard 는 사이트 공용 head 가 이미 jsDelivr 에서 받는 의존성이라 그대로 둔다(범위 밖 위험: CDN 장애 시 한글이 시스템 글꼴로 찍힘).
# 내 판단: 6주에 걸치는 달은 넘친 날을 같은 요일 첫 줄 빈칸에 넣는다(2027-01 의 31일). 템플릿 오른쪽 아래 Gemini 워터마크(✦)는 손대지 않았다.
git add src/main/resources/templates/runners/announce.html src/main/resources/static/js/announce-generator.js src/main/resources/static/css/runners.css src/main/resources/static/css/fonts src/main/resources/static/image/announce src/test/java/me/singingsandhill/calendar/runner/presentation/controller/RunnerAnnouncePageTest.java src/main/java/me/singingsandhill/calendar/runner/CLAUDE.md docs/guides/git-commit.md
git commit -m "feat(runners): 공지 이미지 생성기를 크루 템플릿 4종 위 글씨 입력으로 교체" -m "/runners/announce 의 흰 배경 + crew_logo 1080x1080 생성기를 크루가 실제로 쓰는 템플릿 4종(정기런 포스터 초록·보라, DATE/PLACE/PACE/JOIN 상세 안내, 월간 일정표)으로 교체했다. 템플릿 원본 1790x2240 PNG 4장(합 15MB)은 1080x1350 WebP q95(합 약 380KB, 그라데이션 얼룩 무손실 대비 육안 차이 없음)로 static/image/announce/ 에 두고, 템플릿 라디오 썸네일에서 고르면 입력칸이 배치별로 바뀌며 입력 즉시 캔버스 미리보기가 갱신된다(생성 버튼 제거, 다운로드는 97runners_<템플릿>_<날짜|월>.png). 입력: 포스터 = 제목(기본 정기런)·날짜·시간(기본 19:30)·장소 -> 26.12.23 / 19:30 형식, 상세 안내 = 날짜·시간·안내 문구·장소·페이스·참여 방법(기본값은 기존 게시물 문구) -> 12월 23일 (수)   7:30 PM 형식, 월간 일정표 = 월(지난달~11개월 뒤, 기본 다음 달)·일정 행(일+문구, 추가/삭제) -> 월 약어(DEC), 칸마다 날짜 띠, 일정일 노란 동그라미 + -15도 노란 문구(칸 폭 줄바꿈, 기울인 외곽이 칸을 넘으면 축소), 그 달에 없는 칸은 배경색으로 지움(옆 칸과 공유하는 세로선은 유지), 6주 달은 넘친 날을 같은 요일 첫 줄 빈칸에. 좌표·크기는 카카오톡 공유본(1080x1350) 5장의 글자 잉크 상자를 픽셀로 재서 정했고 템플릿의 라벨·칸 선 위치가 공유본과 1~2px 이내로 같음을 확인했다. 글꼴은 후보를 공유본 글자 상자에 맞춰 그린 픽셀 겹침률(IoU)로 골랐다: 포스터 숫자 Anton 0.81~0.84(Pretendard 가로 압축 0.73), 월 약어 Alumni Sans 900 0.905(Anton 0.882), 포스터 한글 Pretendard 800(평균 0.92, Noto Sans KR 700/800 보다 높음), 상세 안내 Pretendard 500, 날짜 숫자 Pretendard 200 22px(0.63), 칸 문구 Pretendard 900 28px. 그리기는 브라우저 캔버스라 서버(Docker/Ubuntu)에 글꼴 설치가 필요 없고, Anton·Alumni Sans(OFL, 라이선스 전문 동봉, 합 30KB)는 static/css/fonts/ 에 자체 호스팅해 runners.css @font-face 로 연결했다 — runners. 서브도메인은 /css/ 등 정적 접두사만 같은 출처로 서빙하므로(HostRoutingFilter) 다른 경로면 메인 호스트로 301 돼 교차 출처 글꼴이 막힌다. 공용 head 의 Pretendard 는 preload->onload 비동기라 캔버스가 먼저 그려지면 시스템 글꼴로 찍히므로 이 페이지만 같은 CSS 를 렌더 차단 stylesheet 로 한 번 더 건다(extraStylesheets). 배경 URL 은 콘텐츠 해시가 붙으므로 JS 하드코딩 대신 템플릿의 data-bg 에서 읽는다. 검증: RunnerAnnouncePageTest(템플릿 4종·data-bg 렌더, 배경 4장 존재, 글꼴 /css/fonts/ 자체 호스팅·runners.css 연결, Pretendard 동기 stylesheet — 4건) 3건 RED 선확인 후 GREEN, 글꼴 경로 가드는 이후 추가해 단독 실행 4건 GREEN. ./gradlew cleanTest test --no-daemon 194클래스 1,246테스트 failures 0 errors 0 skipped 0(글꼴 가드 추가 전 실행). 렌더 HTML 덤프 + 정적 서버 + 헤드리스 Chrome(CDP)으로 4종을 공유본과 같은 값으로 그려 나란히 비교 — 포스터 한글 잉크 높이 92/91px·폭 256/257px, 숫자 높이 160/160px·폭 648/637·408/419px, 상세 안내 폭 1% 이내, 일정표 빈칸 지우기 일치. 2027-01(31일 첫 줄)·2027-05(30·31일 첫 줄)·범위 밖 날짜(40일) 무시·긴 문구 축소, 템플릿 전환 시 입력칸 전환, 일정 행 삭제, 모바일 390px 가로 넘침 없음, JS 예외 0 확인. ADR 없음 — UI 교체이고 정책·구조 결정 변경 아님(README 비결정성 변경 문턱). runner/CLAUDE.md 에 생성기 사실·글꼴 경로 제약 추가. 범위 밖(보고만): static/image/Schedule_202601.png 는 코드 어디서도 쓰지 않는 자산이라 남겨 둠, 템플릿 오른쪽 아래 Gemini 워터마크는 그대로 둠, Pretendard 는 사이트 공용 jsDelivr 의존이라 CDN 장애 시 한글이 시스템 글꼴로 찍힐 수 있음."

# Commit 249 — ⏳ TODO docs(seo): 외부 링크 전략 검토 + 채널별 글 작성 프롬프트 — 문서만, 다른 커밋과 파일 겹침 없음(git-commit.md 제외). 순서 무관
git add docs/seo/2026-12-19-external-link-strategy.md docs/prompts/external-posts/README.md docs/prompts/external-posts/01-github-pages.md docs/prompts/external-posts/02-notion-portfolio.md docs/prompts/external-posts/03-naver-blog-series.md docs/prompts/external-posts/04-tistory.md docs/prompts/external-posts/05-velog.md docs/prompts/external-posts/06-disquiet.md docs/guides/git-commit.md
git commit -m "docs(seo): 외부 링크 전략 검토와 채널별 글 작성 프롬프트" -m "modutime 역전 전략의 외부 링크 항목을 채널별로 검토했다(docs/seo/2026-12-19-external-link-strategy.md). GitHub Pages 자기소개의 datedate 카드에 서비스 링크가 없고 배포 설명이 실제와 달라 수정안을 냈고, 개인 네이버 블로그 성장 회고 시리즈를 핵심 채널로, 티스토리(청약 블로그)는 소개 1편만, velog·디스콰이엇을 추가했다. 여유 네이버 계정은 다중 계정 홍보 위험으로 제외. docs/prompts/external-posts/ 에 채널별 독립 실행 프롬프트 6개(GitHub Pages, Notion, 네이버 7편 시리즈, 티스토리, velog, 디스콰이엇)와 공통 규칙(지어내지 않기, 글당 링크 1~2개, 채널 간 문단 중복 금지, 공개 저장소이므로 개인정보 제외)을 둔다."

# Commit 250 — ⏳ TODO docs(seo): 네이버 블로그 2026 연말 회고 단편 원고 작성 — 문서만, 다른 커밋과 파일 겹침 없음(git-commit.md 제외, Commit 249 선행 시 git-commit.md 변경분은 249 에 흡수)
git add docs/seo/external-posts/naver/01-2026-year-end-retrospective.md docs/guides/git-commit.md
git commit -m "docs(seo): 네이버 블로그 2026 연말 회고 단편 원고 작성" -m "사용자 지시에 따라 예고·시리즈 목차 없이 1편 완결 형태로 docs/seo/external-posts/naver/01-2026-year-end-retrospective.md 를 작성했다. 기존 네이버 블로그 글 문체(1인칭 평어체, 짧은 문단·잦은 줄바꿈, 담백한 회고 톤)를 반영했다. 저장소 실측(git log 누적 353건·2026년 311건·월별 분포, 자동화 테스트 약 1,250개, ADR 134건, 10월 Docker Compose 전환, 12월 Cloudflare 전환, SEO 리다이렉트·robots.txt 복구, BigQuery 샌드박스 복구, AdSense 4회 거절 대응, GSC 7월->11월 노출 증가 및 12월 2위권)과 사용자 제공 2026-12-19 실측 캡처 2종(이용 현황: 일정 3,423개·참여자 9,704명·장소 615·메뉴 197·투표 731·평균 2.8명 / GA4 연간: 총 사용자 1.4만·조회수 6.8만·이벤트 25만 및 주간 추이)을 반영해 본문 내 [확인 필요] 항목 없이 바로 발행 가능하게 정리했다. 제목 후보 3개(27~34자), 검색어(개발자 연말 회고) 제목·첫 문단 각 1회, 본문 약 3,388자(공백 포함, 이미지 안내 줄 제외)·소제목 5개·이미지 3장(준비 완료 2장 + 예시 화면 1장)·DateDate 홈 링크 1회(UTM/nofollow 없음)·태그 10개·발행 체크리스트 포함. 블로그 ID·로컬 절대경로·계정명·개인정보·내부 경로 미포함."

# Commit 251 — ⏳ TODO docs(seo): GitHub Pages 자기소개 DateDate 카드 교체안 작성 — 문서만, 다른 커밋과 파일 겹침 없음(git-commit.md 제외, Commit 249·250 을 먼저 실행하면 git-commit.md 변경분은 먼저 실행한 커밋에 흡수)
# 게시(singingsandhill.github.io 푸시, calendar 저장소 About Website 입력)는 사용자가 docs/seo/external-posts/github-pages/CHECKLIST.md 순서대로 직접 한다.
git add docs/seo/external-posts/github-pages docs/guides/git-commit.md
git commit -m "docs(seo): GitHub Pages 자기소개 DateDate 카드 교체안 작성" -m "docs/prompts/external-posts/01-github-pages.md 규칙에 따라 singingsandhill.github.io 의 datedate 카드 교체안을 docs/seo/external-posts/github-pages/ 에 작성했다. datedate-card.html(기존과 같은 클래스 구조, 서비스 링크 Visit DateDate 추가 - nofollow·noreferrer 없음, 사실과 다른 GitHub Pages-friendly static deployment 문구 제거), jsonld-addition.json(WebApplication·UtilitiesApplication·operatingSystem All - 프롬프트의 SoftwareApplication·ProductivityApplication·Web 대신 datedate.site 자체 JSON-LD 값에 맞춘 사용자 결정, author 는 Person @id 참조, 평점·리뷰 없음, 가격 0 offers), sitemap-lastmod.txt(2026-12-19), CHECKLIST.md(적용 순서, calendar 저장소 Website 입력, Rich Results Test 예상 경고, 프로필 README 정정안, 질문 1건, 결정 1건, 문구별 근거표). 수치는 저장소 실측만 썼다(build.gradle, @Test 1,035개+@ParameterizedTest 21개와 최근 전체 실행 1,246~1,259개 -> 1,200+, ADR 134개 -> 130+, 배포는 ADR common/infrastructure/0001·deploy/). 아직 운영에 없는 카카오톡 공유(Commit 248 미배포)와 저장소 근거가 없는 AWS->GCP 이전·비용은 넣지 않았고, Cloudflare 는 DNS 전용이라 프록시 표현을 쓰지 않았다. 원격 index.html 과 로컬 사본 일치를 확인했고, 미리보기 사본에 적용해 JSON-LD 파싱·author 참조 일치·1280px 렌더를 확인했다."

# Commit 252 — ⏳ TODO docs(seo): velog 기술 글 원고(주제 B, Host 헤더 서브도메인 분리) 작성 — 문서만, 다른 커밋과 파일 겹침 없음(git-commit.md 제외, 249~251 을 먼저 실행하면 git-commit.md 변경분은 먼저 실행한 커밋에 흡수)
# 2026-12-20: velog 게시 완료(사용자). 원고 파일은 기록용으로 커밋한다.
# 게시(velog 업로드)는 사용자가 원고 하단 [확인 필요] 질문을 정리한 뒤 직접 한다.
git add docs/seo/external-posts/velog/B-host-header-subdomain-split.md docs/guides/git-commit.md
git commit -m "docs(seo): velog 기술 글 원고 - Host 헤더로 서브도메인 분리" -m "docs/prompts/external-posts/05-velog.md 주제 B 로 docs/seo/external-posts/velog/B-host-header-subdomain-split.md 를 작성했다. 서버비를 아끼려고 e2-micro 한 대에 nginx(80·443)·Spring Boot 앱(127.0.0.1:8081)·다른 프로젝트(/reading/ 8080)를 함께 운영하는 상황을 도입으로, 분리 전 라이브 응답(2026-12-19 curl: 메인 /runners 200, /stock -> 로그인 302)을 증상으로, ADR common/seo/0021 의 선택지 표, nginx server_name·Host 전달, HostRoutingFilter(보안 필터보다 먼저, 호스트 한정 세션 쿠키, 모르는 호스트 통과, 호스트별 robots.txt) 줄인 코드, HostRoutingFilterTest 의 setServerName 도우미와 배포 게이트 함정(b8b7fc1), 남은 한계와 체크리스트 10항목을 담았다. 2026-12-20 1차 개고로 역피라미드 도입, GCP 실측 서버비(7개월 합계 33,204원·월 약 4,700원), 호스트 정책 요약표, forward-headers-strategy·필터 순서(-100) 보강, 배포 후 실측 curl -sI(메인·runners·admin·robots.txt), nginx 단일 파일 바인드 마운트 함정 콜아웃 및 추천 이미지 5종을 반영했다. datedate 링크는 도입부 1회(UTM·nofollow 없음), 그 외는 공개 저장소 파일과 푸시된 커밋만. 서버 계정명·IP·인스턴스 이름·내부 경로 미포함."

# Commit 253 — ⏳ TODO fix(deploy): nginx 디렉터리 바인드 마운트 전환·게이트 전 nginx 동기화·서브도메인 엣지 프로브 — 다른 커밋과 파일 겹침 없음(git-commit.md 제외)
# 배경: 2026-12-20 서브도메인 분리 배포 후 메인(/runners 301·/stock 404)만 반영되고 runners./admin. 은 nginx 가 메인으로 301 을 돌려주는 무한 루프 발생.
#   원인은 compose.yaml 단일 파일 마운트(datedate.conf) + deploy.yml rsync 원자적 교체(호스트 inode 변경) + deploy.sh 의 app 단독 재기동 후 reload 조합.
git add deploy/compose.yaml deploy/deploy.sh src/test/java/me/singingsandhill/calendar/common/infrastructure/config/DeployEdgeGateContractTest.java docs/adr/common/infrastructure/0002-nginx-in-compose-and-certbot-webroot.md docs/operations/deployment.md docs/troubleshooting/deploy-cicd.md docs/guides/git-commit.md
git commit -m "fix(deploy): nginx 디렉터리 마운트 전환 및 edge gate 서브도메인·동기화 가드 추가" -m "2026-12-20 서브도메인 분리 배포 직후 runners.datedate.site 와 admin.datedate.site 가 nginx 에서 메인으로 301 무한 루프를 일으킨 사고를 재발 방지했다. 원인: deploy/compose.yaml 의 datedate.conf·maintenance.html 단일 파일 바인드 마운트가 deploy.yml rsync 원자적 교체(inode 변경) 뒤에도 구 inode 를 계속 물고 있어 nginx -s reload 가 새 server_name 을 못 읽었고, deploy.sh 도 edge_gate 뒤에 reload 를 두며 서브도메인을 검증하지 않았다. 수정: (1) deploy/compose.yaml 의 nginx 볼륨을 ./deploy/nginx 디렉터리 마운트(/etc/nginx/conf.d:ro, /usr/share/nginx/html/maintenance:ro)로 전환해 rsync 교체 뒤에도 새 inode 를 즉시 읽게 했다. (2) deploy/deploy.sh preflight 에서 docker compose config 의 deploy/nginx 디렉터리 마운트 해석과 기동 중 nginx 의 nginx -t 를 선검증한다. (3) sync_nginx 함수를 추가해 edge_gate 앞에서 up -d --no-deps nginx(compose 변경 시 재생성, 미변경 시 no-op)와 동일 컨테이너 시 nginx -t·reload 를 수행한다. (4) edge_gate 에 runners./admin. /robots.txt 200 프로브를 추가하고, 부수 수정으로 health_gate 의 curl 파이프 grep -q 를 here-string 으로 바꿔 ShellCheck v0.12.0 SC2337 pipefail 경고도 해소했다. (5) DeployEdgeGateContractTest 에 마운트·동기화·서브도메인 계약 테스트 3건을 추가해 RED 선확인(3 failed) 후 GREEN(4 passed)을 확인했다. ADR common/infrastructure/0002 보완·deployment.md·deploy-cicd.md(15번) 동기화. 검증: bash -n exit 0, npx shellcheck@4.1.0 -S warning exit 0(경고 0), docker compose config 디렉터리 마운트 해석 확인, DeployEdgeGateContractTest 4/4 GREEN. 전체 ./gradlew build --no-daemon 은 1,261/1,262 통과 — 유일한 실패 1건은 범위 밖 기존 테스트(SchedulePageShareTest WithoutKakaoKey)가 로컬 .env 의 KAKAO_JAVASCRIPT_KEY 를 읽어 발생한 환경 의존 이슈로 별도 보고."

# =====================================================================
# ⏳ SCHEDULED — /guides 잔여 주간 순차 발행 커밋 예약 (Week 2 ~ Week 5, 주 1편)
# =====================================================================
# 주의: 아래 Commit 236~239 는 Commit 235 와 함께 실행하지 말 것!
#   - Week 1(golden-holidays-meetup-planning) 은 Commit 235 에 반영 완료.
#   - AdSense 5차 재심사 진행 중에는 새 URL 배포 금지(트랙 A: 심사 결과 이후 주 1편씩 / 트랙 B: 심사 전 4주 육성).
#   - 매주 1편 편입 절차(약 3분): docs/seo/drafts/README.md §3 순서대로 초안 복사 -> GuideSlugs.ALL 에 실제 배포일 1줄 추가
#     -> 허브 편수 문구·테스트 3종(GuideSlugsTest, GuidesLocaleRenderingTest, SitemapServiceWhitelistTest) 동기화
#     -> ./gradlew cleanTest test --no-daemon 통과 확인 -> 아래 해당 주차 커밋 실행 -> 주말·장외 윈도우 배포.

# Commit 236 — complete() (게시일 2026-12-20 기준·커밋 대기) feat(guides): 모임 회비·더치페이 차등 정산 및 노쇼 취소비 기준 가이드 발행 (정선 6->7편)
# 2026-12-20: 공유 파일을 먼저 쓰던 244·246·248 이 모두 커밋돼 패치(git apply --cached) 없이 아래 git add 로 그대로 올리면 된다.
# 2026-12-20: 라이브에 2주차 가이드로 가는 링크가 없던 원인은 이 커밋 미배포. /guides 목록·홈 가이드 카드·푸터·/tools 관련 가이드 링크는 모두 GuideSlugs 에서 만들어지므로 이 커밋을 배포하면 함께 생긴다. GuideSlugs 날짜를 2026-12-20 으로 갱신함.
# 운영 게이트(docs/seo/drafts/README.md §2): AdSense 5차 재심사를 이미 요청했다면 판정 전 배포 금지(트랙 A). 배포일이 2026-12-20 이 아니면 GuideSlugs 의 published/modified 를 실제 배포일로 고친 뒤 커밋(미래 날짜는 GuideSlugsTest 가 막음).
# 편입 시 교정 3건: (1) 캡션이 '일정 설명란' 화면을 말하는데 이미지는 step5(시간 후보·겹침 차트)라 캡션을 이미지에 맞게 다시 씀(step2-description.webp 는 이미 2편에서 재사용 중이라 3번째 재사용 대신). (2) s1.p3 의 '2,877개 일정 중 장소 투표+설명 활용 모임은 이탈이 적고 확정이 빠르다' 는 근거 집계가 없는 데이터 주장이라 경험적 조언 문장으로 교체(ko·en). (3) 허브 편수 6->7 + seo.guides.description 주제 목록에 회비·정산 추가(ko 141자·en 158자).
git add src/main/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugs.java src/main/resources/templates/guides/meetup-budget-and-noshow-rules.html src/main/resources/templates/tools/index.html src/main/resources/templates/tools/split-bill.html src/main/resources/messages.properties src/main/resources/messages_en.properties src/test/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugsTest.java src/test/java/me/singingsandhill/calendar/datedate/presentation/controller/GuidesLocaleRenderingTest.java src/test/java/me/singingsandhill/calendar/common/application/service/SitemapServiceWhitelistTest.java src/test/java/me/singingsandhill/calendar/common/presentation/HeadSeoSmokeTest.java CLAUDE.md src/main/java/me/singingsandhill/calendar/datedate/application/CLAUDE.md src/main/resources/templates/fragments/CLAUDE.md docs/seo/drafts/README.md docs/guides/git-commit.md
git commit -m "feat(guides): 모임 회비·차등 더치페이·노쇼 취소비 가이드 발행 (주간 순차 2/5)" -m "docs/seo/drafts/week-2-meetup-budget 초안을 /guides/meetup-budget-and-noshow-rules 로 정식 편입하고(GuideSlugs published=modified=2026-12-20) /tools/split-bill·/tools 허브 관련 목록에서 상호 내부 링크로 연결했다. 정산 방식 4종 비교표·차수별 차등 정산 공식·노쇼 위약금/100원 올림 기준·단톡방 공지 문구 2종·FAQ 3개를 담는다. SEO: title·description·canonical·OG·Article JSON-LD·브레드크럼은 SeoService.getGuideArticleSeo 공통 경로(metaTitle ko 20자/en 41자, summary ko 129자/en 152자), H1 1개, 스크린샷 alt·width·height 지정. 편입 중 교정: 캡션을 실제 이미지(step5 시간 후보·겹침 차트)에 맞게 다시 쓰고, 근거 집계 없는 데이터 주장 1문장(s1.p3)을 조언 문장으로 교체했다. 허브 편수 6->7편(ko·en 3키), 사이트맵 33->34 URL, /guides 허브 lastmod 는 GuideSlugs 최신 modified 로 자동 갱신. 테스트: GuideSlugsTest·SitemapServiceWhitelistTest·GuidesLocaleRenderingTest(마커 100원 단위 올림/100-KRW rounding)·HeadSeoSmokeTest 갱신. 검증: ./gradlew cleanTest test --no-daemon 200클래스 1,259테스트 failures 0 errors 0 skipped 0 (2026-12-20, 245 스테이징분 포함 작업 트리)."

# Commit 237 — ⏳ SCHEDULED (Week 3) feat(guides): 가족 모임·부모님 세대 일정 조율 가이드 발행 (정선 7->8편)
# 선행: Week 2 GSC 색인 확인(최소 7일 경과) -> docs/seo/drafts/week-3-family-gathering/ 편입 + ./gradlew test GREEN
# git add src/main/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugs.java src/main/resources/templates/guides/family-gathering-scheduling.html src/main/resources/messages.properties src/main/resources/messages_en.properties src/test/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugsTest.java src/test/java/me/singingsandhill/calendar/datedate/presentation/controller/GuidesLocaleRenderingTest.java src/test/java/me/singingsandhill/calendar/common/application/service/SitemapServiceWhitelistTest.java docs/seo/drafts/README.md docs/guides/git-commit.md
# git commit -m "feat(guides): 가족 모임·부모님 세대 일정 조율 가이드 발행 (주간 순차 3/5)" -m "docs/seo/drafts/week-3-family-gathering 초안을 정식 편입했다. 가구 대표자 입력 전략·부모님 세대 링크 공유 요령·가족 단톡방 안내 문구 3종을 포함한다. 사이트맵 34->35 URL. 전체 테스트 GREEN 확인 후 주말 장외 배포."

# Commit 238 — ⏳ SCHEDULED (Week 4) feat(guides): 10인 이상 단체 모임 일정 조율·식당 예약 가이드 발행 (정선 8->9편)
# 선행: Week 3 GSC 색인 확인(최소 7일 경과) -> docs/seo/drafts/week-4-large-group/ 편입 + tools/split-bill.html 교차 링크 + ./gradlew test GREEN
# git add src/main/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugs.java src/main/resources/templates/guides/large-group-scheduling-guide.html src/main/resources/templates/tools/split-bill.html src/main/resources/messages.properties src/main/resources/messages_en.properties src/test/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugsTest.java src/test/java/me/singingsandhill/calendar/datedate/presentation/controller/GuidesLocaleRenderingTest.java src/test/java/me/singingsandhill/calendar/common/application/service/SitemapServiceWhitelistTest.java docs/seo/drafts/README.md docs/guides/git-commit.md
# git commit -m "feat(guides): 10인 이상 단체 모임 조율·식당 예약 가이드 발행 (주간 순차 4/5)" -m "docs/seo/drafts/week-4-large-group 초안을 정식 편입했다. 인원 규모별 매트릭스·DateDate 10명 한계 우회(조별 분할/핵심 멤버 선확정)·총무 6단계 체크리스트를 포함한다. 사이트맵 35->36 URL. 전체 테스트 GREEN 확인 후 주말 장외 배포."

# Commit 239 — ⏳ SCHEDULED (Week 5, 선택) feat(guides): 타지역·장거리 모임 중간 지점·시간 선택 가이드 발행 (정선 9->10편)
# 선행: Week 4 GSC 색인 확인(최소 7일 경과) -> docs/seo/drafts/week-5-midpoint-meeting/ 편입 + ./gradlew test GREEN
# git add src/main/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugs.java src/main/resources/templates/guides/midpoint-meeting-planning.html src/main/resources/messages.properties src/main/resources/messages_en.properties src/test/java/me/singingsandhill/calendar/datedate/domain/guide/GuideSlugsTest.java src/test/java/me/singingsandhill/calendar/datedate/presentation/controller/GuidesLocaleRenderingTest.java src/test/java/me/singingsandhill/calendar/common/application/service/SitemapServiceWhitelistTest.java docs/seo/drafts/README.md docs/guides/git-commit.md
# git commit -m "feat(guides): 타지역·장거리 모임 중간 지점·시간 선택 가이드 발행 (주간 순차 5/5)" -m "docs/seo/drafts/week-5-midpoint-meeting 초안을 정식 편입했다. 5개 권역별 교통 거점 기준표·KTX 도착역 배려·30분 시간 투표 활용 5단계 체크리스트를 포함한다. 사이트맵 36->37 URL. 전체 테스트 GREEN 확인 후 주말 장외 배포."
