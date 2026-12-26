package me.singingsandhill.calendar.datedate.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import me.singingsandhill.calendar.datedate.domain.participant.Participant;

/**
 * 참여자 이름 수정·삭제와 투표 항목 삭제 (ADR datedate/domain/0017).
 * 표는 이름 문자열로 저장되므로 이름 변경·참여자 삭제가 세 투표 모두에 반영되는지 실제 DB 왕복으로 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ScheduleEditDeleteIntegrationTest {

    private static final String OWNER_ID = "edit-del-owner";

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
    private EntityManager entityManager;

    private Long scheduleId;
    private Participant alice;
    private Participant bob;
    private Long locationId;
    private Long menuId;
    private Long timeSlotId;

    @BeforeEach
    void setUp() {
        scheduleId = scheduleService.createSchedule(OWNER_ID, 2026, 12, null).getId();
        newRequest();
        alice = participantService.addParticipant(scheduleId, "Alice");
        newRequest();
        bob = participantService.addParticipant(scheduleId, "Bob");
        participantService.updateSelections(alice.getId(), List.of(20));
        newRequest();
        locationId = locationService.addLocation(scheduleId, "강남역").getId();
        menuId = menuService.addMenu(scheduleId, "곱창", null).getId();
        timeSlotId = timeSlotService.addTimeSlot(scheduleId, 20, 1080, 1200).getId();
        newRequest();
        for (String name : List.of("Alice", "Bob")) {
            locationService.vote(locationId, name);
            menuService.vote(menuId, name);
            timeSlotService.vote(timeSlotId, name);
            newRequest();
        }
    }

    private void newRequest() {
        entityManager.flush();
        entityManager.clear();
    }

    private ResultActions rename(Long participantId, String name) throws Exception {
        ResultActions result = mockMvc.perform(patch("/api/participants/" + participantId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"" + name + "\"}"));
        newRequest();
        return result;
    }

    private void assertVoters(String... names) {
        assertThat(locationService.getLocation(locationId).getVoters()).containsExactlyInAnyOrder(names);
        assertThat(menuService.getMenusByScheduleId(scheduleId).get(0).getVoters()).containsExactlyInAnyOrder(names);
        assertThat(timeSlotService.getTimeSlotsByScheduleId(scheduleId).get(0).getVoters())
                .containsExactlyInAnyOrder(names);
    }

    @Test
    @DisplayName("이름을 바꾸면 고른 날짜는 그대로이고 시간·장소·메뉴 표의 이름도 바뀐다")
    void rename_movesVotes() throws Exception {
        rename(alice.getId(), "앨리스")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("앨리스"))
                .andExpect(jsonPath("$.selections[0]").value(20));

        assertThat(participantService.getParticipant(alice.getId()).getName()).isEqualTo("앨리스");
        assertVoters("앨리스", "Bob");
    }

    @Test
    @DisplayName("다른 참여자의 이름으로는 409, 자기 이름의 대소문자만 바꾸는 것은 허용한다")
    void rename_duplicateRejected_caseChangeAllowed() throws Exception {
        rename(alice.getId(), "bob")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_PARTICIPANT"));
        assertVoters("Alice", "Bob");

        rename(alice.getId(), "ALICE").andExpect(status().isOk());
        assertVoters("ALICE", "Bob");
    }

    @Test
    @DisplayName("빈 이름·11자 이름은 400, 없는 참여자는 404")
    void rename_invalid() throws Exception {
        rename(alice.getId(), " ").andExpect(status().isBadRequest());
        rename(alice.getId(), "12345678901").andExpect(status().isBadRequest());
        rename(999_999L, "Carol").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("참여자를 지우면 그 사람의 표만 사라지고, 새 참여자는 남은 사람과 다른 색을 받는다")
    void deleteParticipant_removesVotesAndFreesColor() throws Exception {
        mockMvc.perform(delete("/api/participants/" + alice.getId())).andExpect(status().isNoContent());
        newRequest();

        assertVoters("Bob");
        assertThat(participantService.getParticipantsByScheduleId(scheduleId)).hasSize(1);

        Participant carol = participantService.addParticipant(scheduleId, "Carol");
        assertThat(carol.getColorHex()).isNotEqualTo(bob.getColorHex());
    }

    @Test
    @DisplayName("표가 있는 시간 후보를 지우면 표까지 지워지고, 다시 지우면 404")
    void deleteTimeSlot() throws Exception {
        mockMvc.perform(delete("/api/time-slots/" + timeSlotId)).andExpect(status().isNoContent());
        newRequest();
        assertThat(timeSlotService.getTimeSlotsByScheduleId(scheduleId)).isEmpty();

        mockMvc.perform(delete("/api/time-slots/" + timeSlotId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TIME_SLOT_NOT_FOUND"));
    }

    @Test
    @DisplayName("일정 화면은 편집 버튼과 항목·참여자별 삭제 버튼을 ko/en 으로 렌더한다")
    void rendersEditControls() throws Exception {
        String ko = mockMvc.perform(get("/" + OWNER_ID + "/2026/12"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(ko.split("data-action=\"edit.toggle\"", -1)).hasSize(5); // 참여자·시간·장소·메뉴
        assertThat(ko).contains("aria-label=\"강남역 삭제\"", "aria-label=\"곱창 삭제\"",
                "aria-label=\"Alice 이름 수정\"", "data-location-id=\"" + locationId + "\"");

        String en = mockMvc.perform(get("/" + OWNER_ID + "/2026/12").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(en).contains("aria-label=\"Delete 강남역\"", "aria-label=\"Rename Alice\"")
                .doesNotContain("??schedule.edit");
    }
}
