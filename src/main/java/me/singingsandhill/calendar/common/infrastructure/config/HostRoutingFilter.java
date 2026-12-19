package me.singingsandhill.calendar.common.infrastructure.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 호스트별 영역 분리 (ADR common/seo/0021).
 *
 * <ul>
 *   <li>{@code datedate.site} — 일정 조율 서비스만. {@code /runners/**} 는 러너 호스트로 301,
 *       {@code /stock}·{@code /trading} 과 그 API 는 404.</li>
 *   <li>{@code runners.datedate.site} — 러너 크루 페이지만. 그 외 경로는 메인(관리 경로는 관리 호스트)으로 301.</li>
 *   <li>{@code admin.datedate.site} — 주식·트레이딩 대시보드와 관리자 로그인만. 그 외 경로는 메인(러너 공개 경로는 러너 호스트)으로 301.</li>
 * </ul>
 *
 * <p>경로는 호스트가 바뀌어도 그대로 둔다 — 템플릿의 상대 링크·폼 로그인 URL·보안 규칙을 건드리지 않기 위해서다.
 * 세 호스트 어디에도 해당하지 않는 요청(localhost, 배포 게이트의 내부 호출, 테스트)은 손대지 않고 통과시킨다.
 * 보안 필터보다 먼저 돌아야 메인 호스트의 관리 경로가 로그인 302 대신 404 가 된다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class HostRoutingFilter extends OncePerRequestFilter {

    static final String MAIN_HOST = "datedate.site";
    static final String WWW_HOST = "www.datedate.site";
    static final String RUNNERS_HOST = "runners.datedate.site";
    static final String ADMIN_HOST = "admin.datedate.site";

    /** 관리 호스트 전용 경로 (주식·트레이딩 봇). */
    private static final List<String> ADMIN_PREFIXES = List.of("/stock", "/trading", "/api/stock", "/api/trading");

    /** 서브도메인에서도 그대로 서빙하는 정적 리소스. */
    private static final List<String> STATIC_PREFIXES = List.of("/css/", "/js/", "/image/", "/images/", "/dist/");
    private static final Set<String> STATIC_FILES = Set.of(
            "/favicon.svg", "/favicon.ico", "/apple-touch-icon.png", "/manifest.json", "/logo.png");

    private static final String PRIVATE_ROBOTS = "User-agent: *\nDisallow: /\n";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String host = request.getServerName() == null ? "" : request.getServerName().toLowerCase();
        String path = request.getRequestURI().substring(request.getContextPath().length());

        switch (host) {
            case MAIN_HOST, WWW_HOST -> {
                if (isUnder(path, "/runners")) {
                    redirect(request, response, RUNNERS_HOST);
                    return;
                }
                if (isAdminPath(path)) {
                    response.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return;
                }
            }
            case RUNNERS_HOST -> {
                response.setHeader("X-Robots-Tag", "noindex, nofollow");
                if (servePrivateRobots(path, response)) {
                    return;
                }
                if (path.equals("/") || path.isEmpty()) {
                    redirectToPath(response, RUNNERS_HOST, "/runners");
                    return;
                }
                if (!isUnder(path, "/runners") && !isStatic(path)) {
                    redirect(request, response, isAdminPath(path) ? ADMIN_HOST : MAIN_HOST);
                    return;
                }
            }
            case ADMIN_HOST -> {
                response.setHeader("X-Robots-Tag", "noindex, nofollow");
                if (servePrivateRobots(path, response)) {
                    return;
                }
                if (path.equals("/") || path.isEmpty()) {
                    redirectToPath(response, ADMIN_HOST, "/stock");
                    return;
                }
                // 폼 로그인(/runners/admin/login)·로그인 후 기본 이동(/runners/admin)·로그아웃이 같은 호스트에서
                // 끝나야 세션 쿠키(호스트 한정)가 유지된다 — /runners/admin/** 는 관리 호스트에서도 허용.
                if (!isAdminPath(path) && !isUnder(path, "/runners/admin") && !isStatic(path)) {
                    redirect(request, response, isUnder(path, "/runners") ? RUNNERS_HOST : MAIN_HOST);
                    return;
                }
            }
            default -> {
                // localhost·내부 호출·테스트 — 분리 규칙 미적용
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean isAdminPath(String path) {
        return ADMIN_PREFIXES.stream().anyMatch(prefix -> isUnder(path, prefix));
    }

    private static boolean isStatic(String path) {
        return STATIC_FILES.contains(path) || STATIC_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private static boolean isUnder(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    private static boolean servePrivateRobots(String path, HttpServletResponse response) throws IOException {
        if (!path.equals("/robots.txt")) {
            return false;
        }
        response.setContentType("text/plain;charset=UTF-8");
        response.getOutputStream().write(PRIVATE_ROBOTS.getBytes(StandardCharsets.UTF_8));
        return true;
    }

    private static void redirect(HttpServletRequest request, HttpServletResponse response, String targetHost) {
        String query = request.getQueryString();
        String path = request.getRequestURI();
        redirectToPath(response, targetHost, query == null ? path : path + "?" + query);
    }

    private static void redirectToPath(HttpServletResponse response, String targetHost, String pathAndQuery) {
        response.setStatus(HttpServletResponse.SC_MOVED_PERMANENTLY);
        response.setHeader(HttpHeaders.LOCATION, "https://" + targetHost + pathAndQuery);
    }
}
