package me.singingsandhill.calendar.datedate.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import me.singingsandhill.calendar.datedate.application.service.LocationService;
import me.singingsandhill.calendar.datedate.application.service.MenuService;
import me.singingsandhill.calendar.datedate.application.service.ParticipantService;
import me.singingsandhill.calendar.datedate.application.service.ScheduleService;
import me.singingsandhill.calendar.datedate.application.service.TimeSlotService;
import me.singingsandhill.calendar.datedate.domain.location.LocationRepository;
import me.singingsandhill.calendar.datedate.domain.menu.MenuRepository;
import me.singingsandhill.calendar.datedate.domain.participant.ParticipantRepository;
import me.singingsandhill.calendar.datedate.domain.schedule.ScheduleRepository;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.ScheduleJpaEntity;
import me.singingsandhill.calendar.datedate.infrastructure.warehouse.ScheduleSnapshotReader;

/** 일정 삭제 30일 보관·복구 (ADR datedate/domain/0018) — 실제 DB 왕복으로 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ScheduleRestoreIntegrationTest {

    private static final String OWNER_ID = "restore-owner";
    private static final String SCHEDULE_URL = "/api/owners/" + OWNER_ID + "/schedules/2026/12";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ScheduleService scheduleService;
    @Autowired
    private ParticipantService participantService;
    @Autowired
    private LocationService locationService;
    @Autowired
    private MenuService menuService;
    @Autowired
    private TimeSlotService timeSlotService;
    @Autowired
    private ScheduleRepository scheduleRepository;
    @Autowired
    private ParticipantRepository participantRepository;
    @Autowired
    private LocationRepository locationRepository;
    @Autowired
    private MenuRepository menuRepository;
    @Autowired
    private EntityManager entityManager;

    private Long scheduleId;
    private Long participantId;
    private Long locationId;
    private Long menuId;
    private Long timeSlotId;

    @BeforeEach
    void setUp() {
        scheduleId = scheduleService.createSchedule(OWNER_ID, 2026, 12, null).getId();
        newRequest();
        participantId = participantService.addParticipant(scheduleId, "Alice").getId();
        participantService.updateSelections(participantId, List.of(20));
        newRequest();
        locationId = locationService.addLocation(scheduleId, "강남역").getId();
        menuId = menuService.addMenu(scheduleId, "곱창", null).getId();
        timeSlotId = timeSlotService.addTimeSlot(scheduleId, 20, 1080, 1200).getId();
        newRequest();
        locationService.vote(locationId, "Alice");
        menuService.vote(menuId, "Alice");
        timeSlotService.vote(timeSlotId, "Alice");
        newRequest();
    }

    private void newRequest() {
        entityManager.flush();
        entityManager.clear();
    }

    private void deleteSchedule() throws Exception {
        mockMvc.perform(delete(SCHEDULE_URL)).andExpect(status().isNoContent());
        newRequest();
    }

    private ResultActions restore(String ownerId, Long id) throws Exception {
        ResultActions result = mockMvc.perform(
                post("/api/owners/" + ownerId + "/schedules/deleted/" + id + "/restore"));
        newRequest();
        return result;
    }

    private String dashboard(String lang) throws Exception {
        return mockMvc.perform(get("/" + OWNER_ID).param("lang", lang))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void moveDeletedAt(LocalDateTime deletedAt) {
        entityManager.createQuery("UPDATE ScheduleJpaEntity s SET s.deletedAt = :at WHERE s.id = :id")
                .setParameter("at", deletedAt).setParameter("id", scheduleId).executeUpdate();
        newRequest();
    }

    @Test
    @DisplayName("삭제하면 일정과 그 참여자·후보를 다시 열거나 고칠 수 없다")
    void deleted_isUnreachable() throws Exception {
        deleteSchedule();

        mockMvc.perform(get(SCHEDULE_URL)).andExpect(status().isNotFound());
        assertThat(scheduleRepository.findById(scheduleId)).isEmpty();
        assertThat(scheduleRepository.findAllByOwnerId(OWNER_ID)).isEmpty();

        String vote = "{\"voterName\": \"Alice\"}";
        for (String url : List.of("/api/locations/" + locationId, "/api/menus/" + menuId,
                "/api/time-slots/" + timeSlotId)) {
            mockMvc.perform(post(url + "/votes").contentType(MediaType.APPLICATION_JSON).content(vote))
                    .andExpect(status().isNotFound());
            mockMvc.perform(delete(url)).andExpect(status().isNotFound());
        }
        mockMvc.perform(delete("/api/participants/" + participantId)).andExpect(status().isNotFound());
        mockMvc.perform(delete(SCHEDULE_URL)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("삭제한 일정은 통계·인기·데이터 내보내기에서 빠진다")
    void deleted_isExcludedFromAggregates() throws Exception {
        long schedules = scheduleRepository.count();
        long participants = participantRepository.count();
        long locationVotes = locationRepository.countAllVotes();
        long menuVotes = menuRepository.countAllVotes();
        int popular = locationRepository.findAllOrderByPopularity().size();
        int popularMenus = menuRepository.findAllOrderByPopularity().size();

        deleteSchedule();

        assertThat(scheduleRepository.count()).isEqualTo(schedules - 1);
        assertThat(scheduleRepository.findAllCreatedAt()).hasSize((int) schedules - 1);
        assertThat(participantRepository.count()).isEqualTo(participants - 1);
        assertThat(participantRepository.findAllAvailability()).noneMatch(p -> p.scheduleId().equals(scheduleId));
        assertThat(locationRepository.countAllVotes()).isEqualTo(locationVotes - 1);
        assertThat(menuRepository.countAllVotes()).isEqualTo(menuVotes - 1);
        assertThat(locationRepository.findAllOrderByPopularity()).hasSize(popular - 1);
        assertThat(menuRepository.findAllOrderByPopularity()).hasSize(popularMenus - 1);
        assertThat(new ScheduleSnapshotReader(entityManager).readAll())
                .noneMatch(row -> row.scheduleId() == scheduleId);
    }

    @Test
    @DisplayName("되돌리면 참여자가 고른 날짜와 표가 그대로 돌아온다")
    void restore_bringsEverythingBack() throws Exception {
        deleteSchedule();
        restore(OWNER_ID, scheduleId).andExpect(status().isNoContent());

        mockMvc.perform(get(SCHEDULE_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(scheduleId))
                .andExpect(jsonPath("$.participants[0].selections[0]").value(20))
                .andExpect(jsonPath("$.locations[0].voters[0]").value("Alice"))
                .andExpect(jsonPath("$.menus[0].voters[0]").value("Alice"))
                .andExpect(jsonPath("$.timeSlots[0].voters[0]").value("Alice"));
        assertThat(scheduleService.getRestorableSchedules(OWNER_ID)).isEmpty();
        restore(OWNER_ID, scheduleId).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("다른 페이지의 삭제 일정은 되돌릴 수 없다")
    void restore_otherOwner_notFound() throws Exception {
        deleteSchedule();
        restore("someone-else", scheduleId).andExpect(status().isNotFound());
        assertThat(scheduleService.getRestorableSchedules(OWNER_ID)).hasSize(1);
    }

    @Test
    @DisplayName("같은 달을 다시 만들 수 있고, 새 일정이 있으면 되돌리기는 409")
    void recreateSameMonth_thenRestoreConflicts() throws Exception {
        deleteSchedule();
        Long recreatedId = scheduleService.createSchedule(OWNER_ID, 2026, 12, null).getId();
        newRequest();

        restore(OWNER_ID, scheduleId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SCHEDULE_RESTORE_CONFLICT"));

        deleteSchedule(); // 같은 달을 두 번 지워도 유니크 제약에 걸리지 않는다
        assertThat(scheduleService.getRestorableSchedules(OWNER_ID)).extracting("id")
                .containsExactlyInAnyOrder(scheduleId, recreatedId);
        restore(OWNER_ID, scheduleId).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("안내한 날까지는 되돌릴 수 있고, 지나면 정리 작업이 참여자·표까지 영구 삭제한다")
    void purge_afterRetention() throws Exception {
        deleteSchedule();
        LocalDateTime today = LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul"));

        moveDeletedAt(today.toLocalDate().minusDays(30).atStartOfDay());
        assertThat(scheduleService.getRestorableSchedules(OWNER_ID)).hasSize(1);
        assertThat(scheduleService.purgeExpiredSchedules()).isZero();

        moveDeletedAt(today.toLocalDate().minusDays(30).atStartOfDay().minusSeconds(1));
        assertThat(scheduleService.getRestorableSchedules(OWNER_ID)).isEmpty();
        restore(OWNER_ID, scheduleId).andExpect(status().isNotFound());
        assertThat(scheduleService.purgeExpiredSchedules()).isEqualTo(1);
        newRequest();
        assertThat(entityManager.find(ScheduleJpaEntity.class, scheduleId)).isNull();
        for (String table : List.of("Participant", "Location", "Menu", "TimeSlot")) {
            assertThat(entityManager.createQuery("SELECT COUNT(e) FROM " + table
                    + "JpaEntity e WHERE e.schedule.id = :id", Long.class)
                    .setParameter("id", scheduleId).getSingleResult()).as(table).isZero();
        }
    }

    @Test
    @DisplayName("대시보드는 삭제한 일정이 있을 때만 되돌리기 목록을 ko/en 으로 보여 준다")
    void dashboard_showsRestoreList() throws Exception {
        assertThat(dashboard("ko")).doesNotContain("deleted-schedules");

        deleteSchedule();
        assertThat(dashboard("ko")).contains("최근 삭제한 일정 1개", "까지 되돌릴 수 있어요",
                "data-schedule-id=\"" + scheduleId + "\"", "되돌리기");
        assertThat(dashboard("en")).contains("Recently deleted (1)", "Restorable until", "Restore")
                .doesNotContain("??dashboard");
    }
}
