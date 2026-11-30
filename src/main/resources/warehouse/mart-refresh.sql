-- DateDate GA4 export -> datedate_mart rollup refresh (BigQuery sandbox, asia-northeast3)
--
-- 왜: 샌드박스(결제 미연결)에서는 새 테이블이 59일 뒤 자동 삭제된다(데이터셋 기본 만료 59일).
--     원시 events_YYYYMMDD 를 일 단위 요약으로 접어 두고, 59일 안에 다시 만들어(CREATE OR REPLACE)
--     만료 시계를 리셋한다. 원시 테이블이 사라진 날짜는 기존 마트 행을 그대로 이어 받는다.
-- 주기: 매주 월요일 12:40 KST — WarehouseScheduler 가 이 파일을 그대로 BigQuery 스크립트 작업으로 제출한다.
--       샌드박스는 예약 쿼리(Data Transfer Service)가 막혀 있어("Billing is disabled") 앱이 대신 돈다.
--       59일 넘게 실행이 빠지면 마트가 만료돼 사라진다. 수동 실행은 BigQuery 콘솔에 이 파일을 붙여 넣는다.
-- 비용: 원시 전체 스캔 ~30MB/회 — 무료 1TB/월 대비 무시 가능.
-- 결정 근거: docs/adr/common/analytics/0001-ga4-bigquery-sandbox-pipeline.md

-- 1) 일×이벤트 이름 집계. 'http' 로 시작하는 이름은 2026-11-30 이전 GTM 오설정({{Page URL}} 이벤트) 잔재라 제외.
CREATE OR REPLACE TABLE `datedate-analytics.datedate_mart.daily_events` AS
WITH fresh AS (
  SELECT PARSE_DATE('%Y%m%d', event_date) AS event_day, event_name,
         COUNT(*) AS events, COUNT(DISTINCT user_pseudo_id) AS users
  FROM `datedate-analytics.analytics_516824378.events_*`
  WHERE NOT STARTS_WITH(event_name, 'http')
  GROUP BY 1, 2)
SELECT * FROM fresh
UNION ALL
SELECT * FROM `datedate-analytics.datedate_mart.daily_events`
WHERE event_day NOT IN (SELECT DISTINCT event_day FROM fresh);

-- 2) 일×랜딩 유형×최초 유입 소스 세션 집계.
--    landing: home | schedule(/{owner}/{yyyy}/...) | 콘텐츠 1차 경로 | other
--    first_user_source/medium 은 GA4 traffic_source(사용자 최초 유입) — 세션 소스가 아니다.
CREATE OR REPLACE TABLE `datedate-analytics.datedate_mart.daily_sessions` AS
WITH e AS (
  SELECT event_date, user_pseudo_id AS u,
         (SELECT value.int_value FROM UNNEST(event_params) WHERE key = 'ga_session_id') AS sid,
         event_timestamp AS ts, event_name AS n,
         SPLIT(SPLIT((SELECT value.string_value FROM UNNEST(event_params) WHERE key = 'page_location'), '?')[SAFE_OFFSET(0)], '/') AS seg,
         traffic_source.source AS src, traffic_source.medium AS med
  FROM `datedate-analytics.analytics_516824378.events_*`
  WHERE event_name IN ('page_view', 'form_submit', 'schedule_created')),
s AS (
  SELECT MIN(event_date) AS event_date, u, sid, ANY_VALUE(src) AS src, ANY_VALUE(med) AS med,
         ARRAY_AGG(IF(n = 'page_view', STRUCT(seg[SAFE_OFFSET(3)] AS a, seg[SAFE_OFFSET(4)] AS b), NULL)
                   IGNORE NULLS ORDER BY ts LIMIT 1)[SAFE_OFFSET(0)] AS land,
         LOGICAL_OR(n = 'page_view' AND STARTS_WITH(IFNULL(seg[SAFE_OFFSET(4)], ''), '20')) AS sched,
         LOGICAL_OR(n = 'form_submit') AS fs,
         LOGICAL_OR(n = 'schedule_created') AS created
  FROM e GROUP BY u, sid),
fresh AS (
  SELECT PARSE_DATE('%Y%m%d', event_date) AS event_day,
         CASE WHEN IFNULL(land.a, '') = '' THEN 'home'
              WHEN land.a IN ('guide', 'guides', 'faq', 'about', 'use-cases', 'insights', 'tools',
                              'privacy', 'terms', 'runners', 'recap', 'me') THEN land.a
              WHEN STARTS_WITH(IFNULL(land.b, ''), '20') THEN 'schedule'
              ELSE 'other' END AS landing,
         IFNULL(src, '(none)') AS first_user_source, IFNULL(med, '(none)') AS first_user_medium,
         COUNT(*) AS sessions, COUNTIF(sched) AS sessions_to_schedule,
         COUNTIF(fs) AS sessions_form_submit, COUNTIF(created) AS sessions_schedule_created
  FROM s GROUP BY 1, 2, 3, 4)
SELECT * FROM fresh
UNION ALL
SELECT * FROM `datedate-analytics.datedate_mart.daily_sessions`
WHERE event_day NOT IN (SELECT DISTINCT event_day FROM fresh);
