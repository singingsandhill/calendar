package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

import me.singingsandhill.calendar.datedate.application.service.LocationService;
import me.singingsandhill.calendar.datedate.application.service.MenuService;
import me.singingsandhill.calendar.datedate.application.service.ParticipantService;
import me.singingsandhill.calendar.datedate.application.service.ScheduleService;
import me.singingsandhill.calendar.datedate.application.service.TimeSlotService;
import me.singingsandhill.calendar.datedate.domain.location.Location;
import me.singingsandhill.calendar.datedate.domain.menu.Menu;
import me.singingsandhill.calendar.datedate.domain.participant.Participant;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.timeslot.TimeSlot;

/** 웨어하우스 스냅샷 집계 — 일정 단위 카운트와 PII 비포함 (ADR common/analytics/0002). */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ScheduleSnapshotReaderTest {

    @Autowired private ScheduleService scheduleService;
    @Autowired private ParticipantService participantService;
    @Autowired private LocationService locationService;
    @Autowired private MenuService menuService;
    @Autowired private TimeSlotService timeSlotService;
    @Autowired private EntityManager entityManager;

    /** 운영처럼 요청마다 영속성 컨텍스트를 새로 연다 — TimeSlotPersistenceIntegrationTest 와 같은 방식. */
    private void newRequest() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @DisplayName("readAll — 참여자·날짜 저장·장소·메뉴·시간 후보와 각 표 수를 일정 단위로 센다")
    void countsChildrenPerSchedule() {
        Schedule s = scheduleService.createSchedule("snapshot-reader-x1", 2026, 11, null);
        scheduleService.updateSchedule("snapshot-reader-x1", 2026, 11, null, "회식 장소 정하기");
        Participant saved = participantService.addParticipant(s.getId(), "민수");
        participantService.updateSelections(saved.getId(), List.of(3, 14));
        participantService.addParticipant(s.getId(), "지연");
        newRequest();
        Location location = locationService.addLocation(s.getId(), "강남역");
        locationService.vote(location.getId(), "민수");
        // 투표는 요청 1건 = 트랜잭션 1건. flush 없이 같은 컨텍스트에서 연속 투표하면 어댑터의
        // 표 재구성(clear + 재추가)이 첫 표를 한 번 더 저장해 운영에 없는 행이 생긴다.
        newRequest();
        locationService.vote(location.getId(), "지연");
        Menu menu = menuService.addMenu(s.getId(), "삼겹살", null);
        menuService.vote(menu.getId(), "민수");
        TimeSlot slot = timeSlotService.addTimeSlot(s.getId(), 3, 18 * 60, 20 * 60);
        timeSlotService.vote(slot.getId(), "지연");
        newRequest();
        Schedule empty = scheduleService.createSchedule("snapshot-reader-x2", 2026, 12, null);
        newRequest();

        List<ScheduleSnapshotRow> rows = new ScheduleSnapshotReader(entityManager).readAll();

        ScheduleSnapshotRow row = rows.stream().filter(r -> r.scheduleId() == s.getId()).findFirst().orElseThrow();
        assertThat(row.ownerIdHash()).isEqualTo(ScheduleSnapshotReader.sha256Hex("snapshot-reader-x1"));
        assertThat(row.year()).isEqualTo(2026);
        assertThat(row.month()).isEqualTo(11);
        assertThat(row.hasDescription()).isTrue();
        assertThat(row.participantCount()).isEqualTo(2);
        assertThat(row.participantsWithSelection()).isEqualTo(1);
        assertThat(row.lastParticipantUpdate()).isNotNull();
        assertThat(row.locationCount()).isEqualTo(1);
        assertThat(row.locationVoteCount()).isEqualTo(2);
        assertThat(row.menuCount()).isEqualTo(1);
        assertThat(row.menuVoteCount()).isEqualTo(1);
        assertThat(row.timeSlotCount()).isEqualTo(1);
        assertThat(row.timeSlotVoteCount()).isEqualTo(1);

        ScheduleSnapshotRow emptyRow = rows.stream().filter(r -> r.scheduleId() == empty.getId()).findFirst().orElseThrow();
        assertThat(emptyRow.participantCount()).isZero();
        assertThat(emptyRow.lastParticipantUpdate()).isNull();
        assertThat(emptyRow.hasDescription()).isFalse();
    }

    @Test
    @DisplayName("sha256Hex — 브라우저 DDAnalytics.sha256Hex 와 같은 소문자 hex (표준 벡터 'abc')")
    void sha256HexMatchesStandardVector() {
        assertThat(ScheduleSnapshotReader.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    @DisplayName("스냅샷 행에는 이름·URL·설명 본문·owner 슬러그 원문 필드가 없다")
    void snapshotRowCarriesNoPersonalOrFreeTextFields() {
        List<String> components = Arrays.stream(ScheduleSnapshotRow.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();

        assertThat(components).doesNotContain("name", "voterName", "participantName", "url", "description", "ownerId");
    }
}
