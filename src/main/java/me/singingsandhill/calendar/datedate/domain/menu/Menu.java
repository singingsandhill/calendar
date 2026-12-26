package me.singingsandhill.calendar.datedate.domain.menu;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

public class Menu {

    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_URL_LENGTH = 500;
    /** http:// 또는 https:// 로 시작하고 공백·제어문자 없이 호스트가 이어지는 URL 만 허용한다. */
    public static final String SAFE_HTTP_URL_REGEX =
            "(?i)^\\s*https?://[^\\s/\\x00-\\x1F\\x7F][^\\s\\x00-\\x1F\\x7F]*\\s*$";
    private static final Pattern SAFE_HTTP_URL = Pattern.compile(SAFE_HTTP_URL_REGEX);

    private Long id;
    private final Long scheduleId;
    private final String name;
    private final String url;
    private final List<String> voters;
    private final LocalDateTime createdAt;

    public Menu(Long scheduleId, String name, String url) {
        this(null, scheduleId, name, normalizeAndValidateNewUrl(url), new ArrayList<>(), LocalDateTime.now());
    }

    public Menu(Long id, Long scheduleId, String name, String url, List<String> voters, LocalDateTime createdAt) {
        validateName(name);
        validateUrlLength(url);
        this.id = id;
        this.scheduleId = scheduleId;
        this.name = name;
        this.url = url;
        this.voters = new ArrayList<>(voters);
        this.createdAt = createdAt;
    }

    public static boolean isSafeHttpUrl(String url) {
        return url != null && SAFE_HTTP_URL.matcher(url).matches();
    }

    private static String normalizeAndValidateNewUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String trimmed = url.trim();
        if (trimmed.length() > MAX_URL_LENGTH) {
            throw new IllegalArgumentException("Menu URL cannot exceed " + MAX_URL_LENGTH + " characters");
        }
        if (!isSafeHttpUrl(trimmed)) {
            throw new IllegalArgumentException("Menu URL must start with http:// or https://");
        }
        return trimmed;
    }

    private void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Menu name cannot be blank");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Menu name cannot exceed " + MAX_NAME_LENGTH + " characters");
        }
    }

    private void validateUrlLength(String url) {
        if (url != null && url.length() > MAX_URL_LENGTH) {
            throw new IllegalArgumentException("Menu URL cannot exceed " + MAX_URL_LENGTH + " characters");
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getScheduleId() {
        return scheduleId;
    }

    public String getName() {
        return name;
    }

    public String getUrl() {
        return url;
    }

    /** 렌더링·API 노출용 안전 URL — 기존 DB 에 비표준 스킴 값이 있더라도 http(s) 외에는 null 을 돌려준다. */
    public String getSafeUrl() {
        return isSafeHttpUrl(url) ? url.trim() : null;
    }

    public List<String> getVoters() {
        return Collections.unmodifiableList(voters);
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public int getVoteCount() {
        return voters.size();
    }

    public boolean hasVoter(String voterName) {
        return voters.stream()
                .anyMatch(v -> v.equalsIgnoreCase(voterName));
    }

    public void addVote(String voterName) {
        if (voterName == null || voterName.isBlank()) {
            throw new IllegalArgumentException("Voter name cannot be blank");
        }
        if (hasVoter(voterName)) {
            throw new IllegalStateException("Already voted for this menu");
        }
        voters.add(voterName);
    }

    /** 참여자 이름 변경을 표에 반영한다. 새 이름의 표가 이미 있으면 하나로 합친다. */
    public void renameVoter(String oldName, String newName) {
        if (!hasVoter(oldName)) {
            return;
        }
        removeVote(oldName);
        if (!hasVoter(newName)) {
            addVote(newName);
        }
    }

    public void removeVote(String voterName) {
        voters.removeIf(v -> v.equalsIgnoreCase(voterName));
    }
}
