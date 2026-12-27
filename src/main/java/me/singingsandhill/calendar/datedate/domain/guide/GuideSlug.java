package me.singingsandhill.calendar.datedate.domain.guide;

import java.time.LocalDate;

/**
 * /guides 기사 1건의 메타데이터.
 *
 * <p>{@code published}/{@code modified} 는 사이트맵 lastmod, Article JSON-LD 의
 * datePublished/dateModified, 화면 바이라인 3곳의 단일 진실원이다 — 기사 본문을
 * 수정하면 반드시 {@link GuideSlugs} 의 {@code modified} 를 함께 갱신한다
 * (ADR common/seo/0003 신뢰 가능한 lastmod 정책).
 *
 * <p>{@code imageFile} 은 기사 본문의 대표 스크린샷 파일명({@code static/image/guide/{ko|en}/<imageFile>})으로,
 * Article JSON-LD {@code image} 를 공용 og-image 대신 기사별 실제 화면과 일치시킨다.
 */
public record GuideSlug(String slug, LocalDate published, LocalDate modified, String imageFile) {

    public GuideSlug {
        if (imageFile == null || imageFile.isBlank()
                || !imageFile.endsWith(".webp")
                || imageFile.contains("/") || imageFile.contains("\\") || imageFile.contains("..")) {
            throw new IllegalArgumentException("guide imageFile must be a plain .webp filename: " + imageFile);
        }
    }
}
